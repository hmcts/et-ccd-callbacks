package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiJobQueueProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiJobQueueRepository;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;

@ExtendWith(MockitoExtension.class)
class AiJobQueueServiceTest {

    private static final String CASE_ID = "1756969501994958";
    private static final long CASE_REF = 1_756_969_501_994_958L;

    @Mock
    private AiJobQueueRepository queueRepository;

    private AiJobQueueProperties queueProperties;
    private SimpleMeterRegistry meterRegistry;
    private AiJobQueueService queueService;

    @BeforeEach
    void setUp() {
        queueProperties = new AiJobQueueProperties();
        queueProperties.setEnabled(true);
        meterRegistry = new SimpleMeterRegistry();
        queueService = new AiJobQueueService(queueRepository, queueProperties, meterRegistry);
    }

    @Test
    void enqueueIfAbsent_insertsRowAndIncrementsMetric() {
        when(queueRepository.enqueueIfAbsent(
                eq(CASE_REF), eq("ET1_VETTING"), eq(ENGLANDWALES_CASE_TYPE_ID), any(Instant.class)))
                .thenReturn(1);

        boolean enqueued = queueService.enqueueIfAbsent(CASE_ID, ENGLANDWALES_CASE_TYPE_ID, AiJobType.ET1_VETTING);

        assertThat(enqueued).isTrue();
        assertThat(meterRegistry.counter("et.ai.queue.enqueued", "job_type", "et1_vetting").count()).isEqualTo(1.0);
    }

    @Test
    void enqueueIfAbsent_returnsFalseWhenDuplicateRowExists() {
        when(queueRepository.enqueueIfAbsent(
                eq(CASE_REF), eq("ET1_VETTING"), eq(ENGLANDWALES_CASE_TYPE_ID), any(Instant.class)))
                .thenReturn(0);

        boolean enqueued = queueService.enqueueIfAbsent(CASE_ID, ENGLANDWALES_CASE_TYPE_ID, AiJobType.ET1_VETTING);

        assertThat(enqueued).isFalse();
        assertThat(meterRegistry.find("et.ai.queue.enqueued").counters()).isEmpty();
    }

    @Test
    void enqueueOrRequeueTerminal_resetsTerminalRowAndIncrementsMetric() {
        when(queueRepository.enqueueOrRequeueTerminal(
                eq(CASE_REF), eq("ET1_VETTING"), eq(ENGLANDWALES_CASE_TYPE_ID), any(Instant.class)))
                .thenReturn(1);

        boolean enqueued = queueService.enqueueOrRequeueTerminal(
                CASE_ID, ENGLANDWALES_CASE_TYPE_ID, AiJobType.ET1_VETTING);

        assertThat(enqueued).isTrue();
        assertThat(meterRegistry.counter("et.ai.queue.enqueued", "job_type", "et1_vetting").count()).isEqualTo(1.0);
    }

    @Test
    void enqueueIfAbsent_failsOpenAndRecordsMetricWhenRepositoryThrows() {
        when(queueRepository.enqueueIfAbsent(
                eq(CASE_REF), eq("ET1_VETTING"), eq(ENGLANDWALES_CASE_TYPE_ID), any(Instant.class)))
                .thenThrow(new RuntimeException("Simulated DB failure"));

        boolean enqueued = queueService.enqueueIfAbsent(CASE_ID, ENGLANDWALES_CASE_TYPE_ID, AiJobType.ET1_VETTING);

        assertThat(enqueued).isFalse();
        assertThat(meterRegistry.counter("et.ai.queue.enqueue_failed", "job_type", "et1_vetting").count())
                .isEqualTo(1.0);
    }

    @Test
    void enqueueIfAbsent_skipsWhenQueueDisabledOrInvalidInput() {
        queueProperties.setEnabled(false);
        assertThat(queueService.enqueueIfAbsent(CASE_ID, ENGLANDWALES_CASE_TYPE_ID, AiJobType.ET1_VETTING)).isFalse();

        queueProperties.setEnabled(true);
        assertThat(queueService.enqueueIfAbsent("not-numeric", ENGLANDWALES_CASE_TYPE_ID, AiJobType.ET1_VETTING))
                .isFalse();
        assertThat(queueService.enqueueIfAbsent(CASE_ID, "", AiJobType.ET1_VETTING)).isFalse();
        assertThat(queueService.enqueueIfAbsent(CASE_ID, ENGLANDWALES_CASE_TYPE_ID, null)).isFalse();

        verify(queueRepository, never()).enqueueIfAbsent(any(), anyString(), anyString(), any());
    }
}
