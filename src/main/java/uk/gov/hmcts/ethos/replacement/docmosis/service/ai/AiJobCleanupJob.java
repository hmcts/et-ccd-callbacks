package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiJobQueueProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiJobQueueRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingPendingResultRepository;

import java.time.Duration;
import java.time.Instant;

/**
 * Periodically purges expired {@code ai_vetting_pending_result} rows and aged
 * completed/failed {@code ai_job_queue} rows across all AI job types.
 */
@Slf4j
@Service
public class AiJobCleanupJob {

    private final AiVettingPendingResultRepository pendingResultRepository;
    private final AiJobQueueRepository queueRepository;
    private final AiJobQueueProperties queueProperties;
    private final MeterRegistry meterRegistry;

    @Autowired
    public AiJobCleanupJob(
            AiVettingPendingResultRepository pendingResultRepository,
            AiJobQueueRepository queueRepository,
            AiJobQueueProperties queueProperties,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.pendingResultRepository = pendingResultRepository;
        this.queueRepository = queueRepository;
        this.queueProperties = queueProperties;
        this.meterRegistry = meterRegistry;
    }

    @Scheduled(fixedDelayString = "${ai.queue.cleanupIntervalMs:3600000}")
    public void cleanupExpiredRecords() {
        Instant now = Instant.now();
        long deletedPending = pendingResultRepository.deleteByExpiresAtBefore(now);
        if (deletedPending > 0) {
            log.info("Cleaned up {} expired ai_vetting_pending_result row(s)", deletedPending);
            recordDeleted("pending_result", deletedPending);
        }

        int retentionDays = Math.max(1, queueProperties.getRetentionDays());
        Instant queueCutoff = now.minus(Duration.ofDays(retentionDays));
        int deletedQueue = queueRepository.deleteCompletedOrFailedBefore(queueCutoff);
        if (deletedQueue > 0) {
            log.info("Cleaned up {} aged ai_job_queue row(s) older than {} day(s)",
                    deletedQueue, retentionDays);
            recordDeleted("job_queue", deletedQueue);
        }
    }

    private void recordDeleted(String table, long count) {
        if (meterRegistry != null) {
            meterRegistry.counter("et.ai.cleanup.deleted", "table", table).increment(count);
        }
    }
}
