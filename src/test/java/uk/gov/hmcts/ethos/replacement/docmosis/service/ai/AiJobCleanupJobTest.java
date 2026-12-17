package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiJobQueueProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiJobQueueRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingPendingResultRepository;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiJobCleanupJobTest {

    @Mock
    private AiVettingPendingResultRepository pendingResultRepository;
    @Mock
    private AiJobQueueRepository queueRepository;

    @Test
    void cleanupExpiredRecords_deletesExpiredPendingAndAgedQueueRowsAndRecordsMetrics() {
        AiJobQueueProperties queueProperties = new AiJobQueueProperties();
        queueProperties.setRetentionDays(7);
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

        when(pendingResultRepository.deleteByExpiresAtBefore(any(Instant.class))).thenReturn(3L);
        when(queueRepository.deleteCompletedOrFailedBefore(any(Instant.class))).thenReturn(5);

        AiJobCleanupJob cleanupJob = new AiJobCleanupJob(
                pendingResultRepository, queueRepository, queueProperties, meterRegistry);

        cleanupJob.cleanupExpiredRecords();

        assertThat(meterRegistry.counter("et.ai.cleanup.deleted", "table", "pending_result").count())
                .isEqualTo(3.0);
        assertThat(meterRegistry.counter("et.ai.cleanup.deleted", "table", "job_queue").count())
                .isEqualTo(5.0);
    }

    @Test
    void cleanupExpiredRecords_doesNotRecordMetricsWhenNothingDeleted() {
        AiJobQueueProperties queueProperties = new AiJobQueueProperties();
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

        when(pendingResultRepository.deleteByExpiresAtBefore(any(Instant.class))).thenReturn(0L);
        when(queueRepository.deleteCompletedOrFailedBefore(any(Instant.class))).thenReturn(0);

        AiJobCleanupJob cleanupJob = new AiJobCleanupJob(
                pendingResultRepository, queueRepository, queueProperties, meterRegistry);

        cleanupJob.cleanupExpiredRecords();

        assertThat(meterRegistry.find("et.ai.cleanup.deleted").counters()).isEmpty();
    }
}
