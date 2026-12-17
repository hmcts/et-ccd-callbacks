package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiExecutorConfig;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiJobQueueProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.OpenAiSdkProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobQueueItem;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiJobQueueRepository;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Polls {@code public.ai_job_queue} for job types with a registered {@link AiJobHandler}
 * and dispatches locked jobs onto the dedicated bounded {@code aiJobTaskExecutor}.
 */
@Slf4j
@Service
public class AiJobQueueProcessor {

    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;
    private static final String JOB_TYPE_TAG = "job_type";
    private static final String OUTCOME_TAG = "outcome";

    private final AiJobQueueRepository queueRepository;
    private final Map<AiJobType, AiJobHandler> handlerRegistry;
    private final AiJobQueueProperties queueProperties;
    private final AiGatewayProperties aiGatewayProperties;
    private final TaskExecutor taskExecutor;
    private final MeterRegistry meterRegistry;
    private final OpenAiSdkProperties openAiSdkProperties;
    private final String processorId;

    public AiJobQueueProcessor(
            AiJobQueueRepository queueRepository,
            List<AiJobHandler> handlers,
            AiJobQueueProperties queueProperties,
            AiGatewayProperties aiGatewayProperties,
            TaskExecutor taskExecutor,
            MeterRegistry meterRegistry) {
        this(queueRepository, handlers, queueProperties, taskExecutor, meterRegistry, aiGatewayProperties, null);
    }

    @Autowired
    public AiJobQueueProcessor(
            AiJobQueueRepository queueRepository,
            List<AiJobHandler> handlers,
            AiJobQueueProperties queueProperties,
            @Qualifier(AiExecutorConfig.AI_JOB_TASK_EXECUTOR) TaskExecutor taskExecutor,
            @Autowired(required = false) MeterRegistry meterRegistry,
            @Autowired(required = false) AiGatewayProperties aiGatewayProperties,
            @Autowired(required = false) OpenAiSdkProperties openAiSdkProperties) {
        this.queueRepository = queueRepository;
        this.handlerRegistry = buildHandlerRegistry(handlers);
        this.queueProperties = queueProperties;
        this.aiGatewayProperties = aiGatewayProperties;
        this.taskExecutor = taskExecutor;
        this.meterRegistry = meterRegistry;
        this.openAiSdkProperties = openAiSdkProperties;
        this.processorId = resolveProcessorId();
    }

    @Scheduled(fixedDelayString = "${ai.queue.pollIntervalMs:5000}")
    public void pollAndProcessJobs() {
        boolean anyProviderEnabled = (aiGatewayProperties != null && aiGatewayProperties.isEnabled())
                || (openAiSdkProperties != null && openAiSdkProperties.isEnabled());
        if (!anyProviderEnabled || !queueProperties.isEnabled() || handlerRegistry.isEmpty()) {
            return;
        }
        int batchSize = Math.max(1, queueProperties.getBatchSize());
        List<AiJobQueueItem> jobs = queueRepository.findClaimableJobs(
                handlerRegistry.keySet(), Instant.now(), PageRequest.of(0, batchSize));
        if (jobs.isEmpty()) {
            return;
        }

        log.info("Found {} claimable job(s) in ai_job_queue", jobs.size());
        int lockMinutes = Math.max(1, queueProperties.getLockDurationMinutes());
        for (AiJobQueueItem job : jobs) {
            Long caseReference = job.getCaseReference();
            AiJobType jobType = job.getJobType();
            Instant now = Instant.now();
            int locked = queueRepository.lockJob(
                    caseReference, jobType, processorId, now.plus(Duration.ofMinutes(lockMinutes)), now);
            if (locked == 0) {
                log.debug("AI {} job for case {} already locked by another instance", jobType, caseReference);
                continue;
            }
            try {
                taskExecutor.execute(() -> processLockedJob(job));
            } catch (RejectedExecutionException ex) {
                queueRepository.releaseLock(caseReference, jobType, processorId);
                if (meterRegistry != null) {
                    meterRegistry.counter("et.ai.executor.rejected", JOB_TYPE_TAG, jobType.getMetricTag()).increment();
                }
                log.warn("AI job executor queue is full; released lock and deferred {} job for case {} to next poll",
                        jobType, caseReference);
                break;
            }
        }
    }

    void processLockedJob(AiJobQueueItem job) {
        Long caseReference = job.getCaseReference();
        AiJobType jobType = job.getJobType();
        AiJobHandler handler = handlerRegistry.get(jobType);
        if (handler == null) {
            queueRepository.releaseLock(caseReference, jobType, processorId);
            log.warn("No AiJobHandler registered for jobType {} (case {}); released lock", jobType, caseReference);
            return;
        }
        int maxRetries = Math.max(1, queueProperties.getMaxRetries());
        long startNanos = System.nanoTime();
        String outcome = "failed";
        try {
            boolean succeeded = handler.process(caseReference, job.getCaseTypeId());
            if (succeeded) {
                queueRepository.markAsCompleted(caseReference, jobType, Instant.now());
                outcome = "completed";
            } else {
                outcome = handleFailure(job, "AI " + jobType + " handler produced no result or failed", maxRetries);
            }
        } catch (Exception ex) {
            log.error("Error processing queued AI {} job for case {}: {}", jobType, caseReference, ex.getMessage(), ex);
            outcome = handleFailure(job, ex.getMessage(), maxRetries);
        } finally {
            recordQueueOutcome(jobType, outcome, System.nanoTime() - startNanos);
        }
    }

    private String handleFailure(AiJobQueueItem job, String rawError, int maxRetries) {
        String errorMessage = StringUtils.abbreviate(
                StringUtils.defaultIfBlank(rawError, "Unknown error"), MAX_ERROR_MESSAGE_LENGTH);
        int nextRetryCount = (job.getRetryCount() == null ? 0 : job.getRetryCount()) + 1;
        Instant now = Instant.now();
        boolean reachedMaxRetries = nextRetryCount >= maxRetries;
        long delaySeconds = (long) Math.max(0, queueProperties.getRetryDelaySeconds()) * nextRetryCount;
        Instant nextRetryAt = reachedMaxRetries ? null : now.plusSeconds(delaySeconds);
        queueRepository.incrementRetryAndMarkFailureIfMax(
                job.getCaseReference(), job.getJobType(), errorMessage, maxRetries, now, nextRetryAt);
        return reachedMaxRetries ? "failed" : "retried";
    }

    private void recordQueueOutcome(AiJobType jobType, String outcome, long durationNanos) {
        if (meterRegistry == null) {
            return;
        }
        String jobTag = jobType.getMetricTag();
        meterRegistry.counter("et.ai.queue.jobs", JOB_TYPE_TAG, jobTag, OUTCOME_TAG, outcome).increment();
        Timer.builder("et.ai.queue.duration")
                .description("End-to-end execution duration of queued AI jobs")
                .tag(JOB_TYPE_TAG, jobTag)
                .tag(OUTCOME_TAG, outcome)
                .register(meterRegistry)
                .record(durationNanos, TimeUnit.NANOSECONDS);
    }

    private static Map<AiJobType, AiJobHandler> buildHandlerRegistry(List<AiJobHandler> handlers) {
        Map<AiJobType, AiJobHandler> registry = new EnumMap<>(AiJobType.class);
        if (handlers != null) {
            for (AiJobHandler handler : handlers) {
                AiJobType jobType = handler.getJobType();
                if (jobType == null) {
                    throw new IllegalStateException("AiJobHandler " + handler.getClass().getName()
                            + " returned a null AiJobType");
                }
                AiJobHandler previous = registry.put(jobType, handler);
                if (previous != null) {
                    throw new IllegalStateException("Duplicate AiJobHandler registered for jobType " + jobType
                            + ": " + previous.getClass().getName() + " and " + handler.getClass().getName());
                }
            }
        }
        return Collections.unmodifiableMap(registry);
    }

    private static String resolveProcessorId() {
        try {
            return InetAddress.getLocalHost().getHostName() + "-" + UUID.randomUUID();
        } catch (UnknownHostException ex) {
            return "ai-job-processor-" + UUID.randomUUID();
        }
    }
}
