package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiVettingExecutorConfig;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.OpenAiSdkProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiVettingQueueJob;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingQueueRepository;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;

/**
 * Polls the {@code ai_vetting_queue} table and dispatches claimable ET1 AI vetting jobs onto
 * the dedicated bounded {@code aiVettingTaskExecutor}.
 */
@Slf4j
@Service
public class AiVettingQueueProcessor {

    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;

    private final AiVettingQueueRepository queueRepository;
    private final Et1AiVettingService et1AiVettingService;
    private final AiGatewayProperties aiGatewayProperties;
    private final TaskExecutor taskExecutor;
    private final MeterRegistry meterRegistry;
    private final OpenAiSdkProperties openAiSdkProperties;
    private final String processorId;

    public AiVettingQueueProcessor(
            AiVettingQueueRepository queueRepository,
            Et1AiVettingService et1AiVettingService,
            AiGatewayProperties aiGatewayProperties,
            TaskExecutor taskExecutor,
            MeterRegistry meterRegistry) {
        this(queueRepository, et1AiVettingService, aiGatewayProperties, taskExecutor, meterRegistry, null);
    }

    @Autowired
    public AiVettingQueueProcessor(
            AiVettingQueueRepository queueRepository,
            Et1AiVettingService et1AiVettingService,
            AiGatewayProperties aiGatewayProperties,
            @Qualifier(AiVettingExecutorConfig.AI_VETTING_TASK_EXECUTOR) TaskExecutor taskExecutor,
            @Autowired(required = false) MeterRegistry meterRegistry,
            @Autowired(required = false) OpenAiSdkProperties openAiSdkProperties) {
        this.queueRepository = queueRepository;
        this.et1AiVettingService = et1AiVettingService;
        this.aiGatewayProperties = aiGatewayProperties;
        this.taskExecutor = taskExecutor;
        this.meterRegistry = meterRegistry;
        this.openAiSdkProperties = openAiSdkProperties;
        this.processorId = resolveProcessorId();
    }

    @Scheduled(fixedDelayString = "${ai.gateway.queuePollIntervalMs:5000}")
    public void pollAndProcessJobs() {
        boolean anyProviderEnabled = aiGatewayProperties.isEnabled()
                || (openAiSdkProperties != null && openAiSdkProperties.isEnabled());
        if (!anyProviderEnabled || !aiGatewayProperties.isQueueEnabled()) {
            return;
        }
        int batchSize = Math.max(1, aiGatewayProperties.getQueueBatchSize());
        List<AiVettingQueueJob> jobs = queueRepository.findClaimableJobs(Instant.now(), PageRequest.of(0, batchSize));
        if (jobs.isEmpty()) {
            return;
        }

        log.info("Found {} claimable job(s) in ai_vetting_queue", jobs.size());
        int lockMinutes = Math.max(1, aiGatewayProperties.getQueueLockDurationMinutes());
        for (AiVettingQueueJob job : jobs) {
            Long caseReference = job.getCaseReference();
            Instant now = Instant.now();
            int locked = queueRepository.lockJob(
                    caseReference, processorId, now.plus(Duration.ofMinutes(lockMinutes)), now);
            if (locked == 0) {
                log.debug("AI vetting queue job for case {} already locked by another instance", caseReference);
                continue;
            }
            try {
                taskExecutor.execute(() -> processLockedJob(job));
            } catch (RejectedExecutionException ex) {
                queueRepository.releaseLock(caseReference, processorId);
                if (meterRegistry != null) {
                    meterRegistry.counter("et.ai.vetting.executor.rejected").increment();
                }
                log.warn("AI vetting executor queue is full; released lock and deferred case {} to next poll",
                        caseReference);
                break;
            }
        }
    }

    void processLockedJob(AiVettingQueueJob job) {
        Long caseReference = job.getCaseReference();
        int maxRetries = Math.max(1, aiGatewayProperties.getQueueMaxRetries());
        try {
            boolean succeeded = et1AiVettingService.processQueuedCase(caseReference, job.getCaseTypeId());
            if (succeeded) {
                queueRepository.markAsCompleted(caseReference, Instant.now());
                recordQueueOutcome("completed");
            } else {
                handleFailure(job, "AI vetting produced no result or failed to submit event", maxRetries);
            }
        } catch (Exception ex) {
            log.error("Error processing queued AI vetting job for case {}: {}", caseReference, ex.getMessage(), ex);
            handleFailure(job, ex.getMessage(), maxRetries);
        }
    }

    private void handleFailure(AiVettingQueueJob job, String rawError, int maxRetries) {
        String errorMessage = StringUtils.abbreviate(
                StringUtils.defaultIfBlank(rawError, "Unknown error"), MAX_ERROR_MESSAGE_LENGTH);
        int nextRetryCount = (job.getRetryCount() == null ? 0 : job.getRetryCount()) + 1;
        Instant now = Instant.now();
        boolean reachedMaxRetries = nextRetryCount >= maxRetries;
        long delaySeconds = (long) Math.max(0, aiGatewayProperties.getQueueRetryDelaySeconds()) * nextRetryCount;
        Instant nextRetryAt = reachedMaxRetries ? null : now.plusSeconds(delaySeconds);
        queueRepository.incrementRetryAndMarkFailureIfMax(
                job.getCaseReference(), errorMessage, maxRetries, now, nextRetryAt);
        recordQueueOutcome(reachedMaxRetries ? "failed" : "retried");
    }

    private void recordQueueOutcome(String outcome) {
        if (meterRegistry != null) {
            meterRegistry.counter("et.ai.vetting.queue.jobs", "outcome", outcome).increment();
        }
    }

    private static String resolveProcessorId() {
        try {
            return InetAddress.getLocalHost().getHostName() + "-" + UUID.randomUUID();
        } catch (UnknownHostException ex) {
            return "ai-vetting-processor-" + UUID.randomUUID();
        }
    }
}
