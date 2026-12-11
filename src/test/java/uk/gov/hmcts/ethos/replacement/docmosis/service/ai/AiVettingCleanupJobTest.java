package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingPendingResultRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingQueueRepository;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiVettingCleanupJobTest {

    @Mock
    private AiVettingPendingResultRepository pendingResultRepository;
    @Mock
    private AiVettingQueueRepository queueRepository;

    @Test
    void cleanupExpiredRecords_deletesExpiredPendingAndAgedQueueRowsAndRecordsMetrics() {
        AiGatewayProperties properties = new AiGatewayProperties();
        properties.setQueueRetentionDays(7);
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

        when(pendingResultRepository.deleteByExpiresAtBefore(any(Instant.class))).thenReturn(3L);
        when(queueRepository.deleteCompletedOrFailedBefore(any(Instant.class))).thenReturn(5);

        AiVettingCleanupJob cleanupJob = new AiVettingCleanupJob(
                pendingResultRepository, queueRepository, properties, meterRegistry);

        cleanupJob.cleanupExpiredRecords();

        assertThat(meterRegistry.counter("et.ai.vetting.cleanup.deleted", "table", "pending_result").count())
                .isEqualTo(3.0);
        assertThat(meterRegistry.counter("et.ai.vetting.cleanup.deleted", "table", "queue").count())
                .isEqualTo(5.0);
    }

    @Test
    void cleanupExpiredRecords_doesNotRecordMetricsWhenNothingDeleted() {
        AiGatewayProperties properties = new AiGatewayProperties();
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

        when(pendingResultRepository.deleteByExpiresAtBefore(any(Instant.class))).thenReturn(0L);
        when(queueRepository.deleteCompletedOrFailedBefore(any(Instant.class))).thenReturn(0);

        AiVettingCleanupJob cleanupJob = new AiVettingCleanupJob(
                pendingResultRepository, queueRepository, properties, meterRegistry);

        cleanupJob.cleanupExpiredRecords();

        assertThat(meterRegistry.find("et.ai.vetting.cleanup.deleted").counters()).isEmpty();
    }
}
