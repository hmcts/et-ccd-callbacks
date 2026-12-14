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
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiJobQueueProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobQueueItem;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.messagequeue.QueueMessageStatus;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiJobQueueRepository;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;

@ExtendWith(MockitoExtension.class)
class AiJobQueueProcessorTest {

    private static final long CASE_REF = 1_756_969_501_994_958L;

    @Mock
    private AiJobQueueRepository queueRepository;
    @Mock
    private AiJobHandler vettingHandler;

    private AiJobQueueProperties queueProperties;
    private AiGatewayProperties properties;
    private SimpleMeterRegistry meterRegistry;
    private AiJobQueueProcessor processor;

    @BeforeEach
    void setUp() {
        lenient().when(vettingHandler.getJobType()).thenReturn(AiJobType.ET1_VETTING);
        queueProperties = new AiJobQueueProperties();
        queueProperties.setEnabled(true);
        queueProperties.setMaxRetries(3);
        properties = new AiGatewayProperties();
        properties.setEnabled(true);
        meterRegistry = new SimpleMeterRegistry();
        processor = new AiJobQueueProcessor(
                queueRepository,
                List.of(vettingHandler),
                queueProperties,
                properties,
                new SyncTaskExecutor(),
                meterRegistry
        );
    }

    @Test
    void constructor_rejectsDuplicateHandlersForSameJobType() {
        AiJobHandler duplicate = mock(AiJobHandler.class);
        when(duplicate.getJobType()).thenReturn(AiJobType.ET1_VETTING);

        assertThatThrownBy(() -> new AiJobQueueProcessor(
                queueRepository,
                List.of(vettingHandler, duplicate),
                queueProperties,
                properties,
                new SyncTaskExecutor(),
                meterRegistry
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Duplicate AiJobHandler");
    }

    @Test
    void pollAndProcessJobs_skipsWhenDisabledOrNoHandlersRegistered() {
        properties.setEnabled(false);
        processor.pollAndProcessJobs();

        properties.setEnabled(true);
        queueProperties.setEnabled(false);
        processor.pollAndProcessJobs();

        queueProperties.setEnabled(true);
        AiJobQueueProcessor emptyProcessor = new AiJobQueueProcessor(
                queueRepository, List.of(), queueProperties, properties, new SyncTaskExecutor(), meterRegistry);
        emptyProcessor.pollAndProcessJobs();

        verify(queueRepository, never()).findClaimableJobs(anyCollection(), any(Instant.class), any(Pageable.class));
    }

    @Test
    void pollAndProcessJobs_locksProcessesAndMarksCompleted() {
        AiJobQueueItem job = AiJobQueueItem.builder()
                .caseReference(CASE_REF)
                .jobType(AiJobType.ET1_VETTING)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .status(QueueMessageStatus.PENDING)
                .retryCount(0)
                .build();
        when(queueRepository.findClaimableJobs(
                eq(Set.of(AiJobType.ET1_VETTING)), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(job));
        when(queueRepository.lockJob(
                eq(CASE_REF), eq(AiJobType.ET1_VETTING), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(1);
        when(vettingHandler.process(CASE_REF, ENGLANDWALES_CASE_TYPE_ID)).thenReturn(true);

        processor.pollAndProcessJobs();

        verify(queueRepository).markAsCompleted(eq(CASE_REF), eq(AiJobType.ET1_VETTING), any(Instant.class));
        assertThat(meterRegistry.counter("et.ai.queue.jobs",
                "job_type", "et1_vetting", "outcome", "completed").count()).isEqualTo(1.0);
        assertThat(meterRegistry.timer("et.ai.queue.duration",
                "job_type", "et1_vetting", "outcome", "completed").count()).isEqualTo(1L);
    }

    @Test
    void pollAndProcessJobs_skipsWhenAlreadyLockedByAnotherInstance() {
        AiJobQueueItem job = AiJobQueueItem.builder()
                .caseReference(CASE_REF)
                .jobType(AiJobType.ET1_VETTING)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .build();
        when(queueRepository.findClaimableJobs(anyCollection(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(job));
        when(queueRepository.lockJob(
                eq(CASE_REF), eq(AiJobType.ET1_VETTING), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(0);

        processor.pollAndProcessJobs();

        verify(vettingHandler, never()).process(CASE_REF, ENGLANDWALES_CASE_TYPE_ID);
    }

    @Test
    void pollAndProcessJobs_incrementsRetryAndMarksFailedAtMaxRetries() {
        AiJobQueueItem job = AiJobQueueItem.builder()
                .caseReference(CASE_REF)
                .jobType(AiJobType.ET1_VETTING)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .retryCount(2)
                .build();
        when(queueRepository.findClaimableJobs(anyCollection(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(job));
        when(queueRepository.lockJob(
                eq(CASE_REF), eq(AiJobType.ET1_VETTING), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(1);
        when(vettingHandler.process(CASE_REF, ENGLANDWALES_CASE_TYPE_ID)).thenReturn(false);

        processor.pollAndProcessJobs();

        verify(queueRepository).incrementRetryAndMarkFailureIfMax(
                eq(CASE_REF), eq(AiJobType.ET1_VETTING), anyString(), eq(3), any(Instant.class), isNull());
        assertThat(meterRegistry.counter("et.ai.queue.jobs",
                "job_type", "et1_vetting", "outcome", "failed").count()).isEqualTo(1.0);
    }

    @Test
    void pollAndProcessJobs_handlesExecutorRejectionGracefully() {
        AiJobQueueItem job = AiJobQueueItem.builder()
                .caseReference(CASE_REF)
                .jobType(AiJobType.ET1_VETTING)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .build();
        when(queueRepository.findClaimableJobs(anyCollection(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(job));
        when(queueRepository.lockJob(
                eq(CASE_REF), eq(AiJobType.ET1_VETTING), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(1);

        TaskExecutor rejectingExecutor = task -> {
            throw new TaskRejectedException("Queue full");
        };
        AiJobQueueProcessor rejectingProcessor = new AiJobQueueProcessor(
                queueRepository,
                List.of(vettingHandler),
                queueProperties,
                properties,
                rejectingExecutor,
                meterRegistry
        );
        rejectingProcessor.pollAndProcessJobs();

        verify(queueRepository).releaseLock(eq(CASE_REF), eq(AiJobType.ET1_VETTING), anyString());
        verify(queueRepository, never()).incrementRetryAndMarkFailureIfMax(
                eq(CASE_REF), eq(AiJobType.ET1_VETTING), anyString(), anyInt(), any(Instant.class), any(Instant.class));
        assertThat(meterRegistry.counter("et.ai.executor.rejected", "job_type", "et1_vetting").count()).isEqualTo(1.0);
    }

    @Test
    void pollAndProcessJobs_schedulesRetryCooldownWhenHandlerThrowsBeforeMaxRetries() {
        AiJobQueueItem job = AiJobQueueItem.builder()
                .caseReference(CASE_REF)
                .jobType(AiJobType.ET1_VETTING)
                .caseTypeId(ENGLANDWALES_CASE_TYPE_ID)
                .retryCount(0)
                .build();
        when(queueRepository.findClaimableJobs(anyCollection(), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(job));
        when(queueRepository.lockJob(
                eq(CASE_REF), eq(AiJobType.ET1_VETTING), anyString(), any(Instant.class), any(Instant.class)))
                .thenReturn(1);
        when(vettingHandler.process(CASE_REF, ENGLANDWALES_CASE_TYPE_ID))
                .thenThrow(new RuntimeException("Transient gateway error"));

        processor.pollAndProcessJobs();

        verify(queueRepository).incrementRetryAndMarkFailureIfMax(
                eq(CASE_REF), eq(AiJobType.ET1_VETTING), eq("Transient gateway error"),
                eq(3), any(Instant.class), any(Instant.class));
        assertThat(meterRegistry.counter("et.ai.queue.jobs",
                "job_type", "et1_vetting", "outcome", "retried").count()).isEqualTo(1.0);
    }
}
