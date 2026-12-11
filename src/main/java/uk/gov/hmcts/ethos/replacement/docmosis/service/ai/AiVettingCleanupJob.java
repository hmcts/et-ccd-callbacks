package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingPendingResultRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingQueueRepository;

import java.time.Duration;
import java.time.Instant;

/**
 * Periodically purges expired {@code ai_vetting_pending_result} rows and aged
 * completed/failed {@code ai_vetting_queue} rows.
 */
@Slf4j
@Service
public class AiVettingCleanupJob {

    private final AiVettingPendingResultRepository pendingResultRepository;
    private final AiVettingQueueRepository queueRepository;
    private final AiGatewayProperties aiGatewayProperties;
    private final MeterRegistry meterRegistry;

    @Autowired
    public AiVettingCleanupJob(
            AiVettingPendingResultRepository pendingResultRepository,
            AiVettingQueueRepository queueRepository,
            AiGatewayProperties aiGatewayProperties,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.pendingResultRepository = pendingResultRepository;
        this.queueRepository = queueRepository;
        this.aiGatewayProperties = aiGatewayProperties;
        this.meterRegistry = meterRegistry;
    }

    @Scheduled(fixedDelayString = "${ai.gateway.cleanupIntervalMs:3600000}")
    public void cleanupExpiredRecords() {
        Instant now = Instant.now();
        long deletedPending = pendingResultRepository.deleteByExpiresAtBefore(now);
        if (deletedPending > 0) {
            log.info("Cleaned up {} expired ai_vetting_pending_result row(s)", deletedPending);
            recordDeleted("pending_result", deletedPending);
        }

        int retentionDays = Math.max(1, aiGatewayProperties.getQueueRetentionDays());
        Instant queueCutoff = now.minus(Duration.ofDays(retentionDays));
        int deletedQueue = queueRepository.deleteCompletedOrFailedBefore(queueCutoff);
        if (deletedQueue > 0) {
            log.info("Cleaned up {} aged ai_vetting_queue row(s) older than {} day(s)",
                    deletedQueue, retentionDays);
            recordDeleted("queue", deletedQueue);
        }
    }

    private void recordDeleted(String table, long count) {
        if (meterRegistry != null) {
            meterRegistry.counter("et.ai.vetting.cleanup.deleted", "table", table).increment(count);
        }
    }
}
