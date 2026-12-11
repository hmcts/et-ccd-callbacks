package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.Pageable;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiVettingQueueJob;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiVettingQueueRepository;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;

@ExtendWith(MockitoExtension.class)
class AiVettingQueueProcessorTest {

    private static final long CASE_REF = 1_756_969_501_994_958L;

    @Mock
    private AiVettingQueueRepository queueRepository;
    @Mock
    private Et1AiVettingService et1AiVettingService;

    private AiGatewayProperties properties;
    private SimpleMeterRegistry meterRegistry;
    private AiVettingQueueProcessor processor;

    @BeforeEach
    void setUp() {
        properties = new AiGatewayProperties();
        properties.setEnabled(true);
        properties.setQueueEnabled(true);
        properties.setQueueMaxRetries(3);
        meterRegistry = new SimpleMeterRegistry();
        processor = new AiVettingQueueProcessor(
                queueRepository,
                et1AiVettingService,
                properties,
                new SyncTaskExecutor(),
                meterRegistry
        );
    }

    @Test
    void pollAndProcessJobs_skipsWhenDisabled() {
        properties.setEnabled(false);

        processor.pollAndProcessJobs();

        verify(queueRepository, never()).findClaimableJobs(any(Instant.class), any(Pageable.class));
    }

    @Test
    void pollAndProcessJobs_locksProcessesAndMarksCompleted() {
        AiVettingQueueJob job = AiVettingQueueJob.builder()
                .caseReference(CASE_REF)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .status(QueueMessageStatus.PENDING)
                .retryCount(0)
                .build();
        when(queueRepository.findClaimableJobs(any(Instant.class), any(Pageable.class))).thenReturn(List.of(job));
        when(queueRepository.lockJob(eq(CASE_REF), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(1);
        when(et1AiVettingService.processQueuedCase(CASE_REF, ENGLANDWALES_CASE_TYPE_ID)).thenReturn(true);

        processor.pollAndProcessJobs();

        verify(queueRepository).markAsCompleted(eq(CASE_REF), any(Instant.class));
        assertThat(meterRegistry.counter("et.ai.vetting.queue.jobs", "outcome", "completed").count()).isEqualTo(1.0);
    }

    @Test
    void pollAndProcessJobs_skipsWhenAlreadyLockedByAnotherInstance() {
        AiVettingQueueJob job = AiVettingQueueJob.builder()
                .caseReference(CASE_REF)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .build();
        when(queueRepository.findClaimableJobs(any(Instant.class), any(Pageable.class))).thenReturn(List.of(job));
        when(queueRepository.lockJob(eq(CASE_REF), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(0);

        processor.pollAndProcessJobs();

        verify(et1AiVettingService, never()).processQueuedCase(CASE_REF, ENGLANDWALES_CASE_TYPE_ID);
    }

    @Test
    void pollAndProcessJobs_incrementsRetryAndMarksFailedAtMaxRetries() {
        AiVettingQueueJob job = AiVettingQueueJob.builder()
                .caseReference(CASE_REF)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .retryCount(2)
                .build();
        when(queueRepository.findClaimableJobs(any(Instant.class), any(Pageable.class))).thenReturn(List.of(job));
        when(queueRepository.lockJob(eq(CASE_REF), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(1);
        when(et1AiVettingService.processQueuedCase(CASE_REF, ENGLANDWALES_CASE_TYPE_ID)).thenReturn(false);

        processor.pollAndProcessJobs();

        verify(queueRepository).incrementRetryAndMarkFailureIfMax(
                eq(CASE_REF), anyString(), eq(3), any(Instant.class), isNull());
        assertThat(meterRegistry.counter("et.ai.vetting.queue.jobs", "outcome", "failed").count()).isEqualTo(1.0);
    }

    @Test
    void pollAndProcessJobs_handlesExecutorRejectionGracefully() {
        TaskExecutor rejectingExecutor = task -> {
            throw new TaskRejectedException("Queue full");
        };
        AiVettingQueueProcessor rejectingProcessor = new AiVettingQueueProcessor(
                queueRepository,
                et1AiVettingService,
                properties,
                rejectingExecutor,
                meterRegistry
        );
        AiVettingQueueJob job = AiVettingQueueJob.builder()
                .caseReference(CASE_REF)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .build();
        when(queueRepository.findClaimableJobs(any(Instant.class), any(Pageable.class))).thenReturn(List.of(job));
        when(queueRepository.lockJob(eq(CASE_REF), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(1);

        rejectingProcessor.pollAndProcessJobs();

        verify(queueRepository).releaseLock(eq(CASE_REF), anyString());
        verify(queueRepository, never()).incrementRetryAndMarkFailureIfMax(
                eq(CASE_REF), anyString(), anyInt(), any(Instant.class), any(Instant.class));
        assertThat(meterRegistry.counter("et.ai.vetting.executor.rejected").count()).isEqualTo(1.0);
    }
}
