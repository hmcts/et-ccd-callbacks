package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiJobQueueProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.AiJobQueueRepository;

import java.time.Instant;

/**
 * Reusable fail-open entry point for enqueueing background AI jobs into {@code public.ai_job_queue}
 * with consistent deduplication, logging, and {@code et.ai.queue.*} metrics.
 */
@Slf4j
@Service
public class AiJobQueueService {

    private static final String JOB_TYPE_TAG = "job_type";

    private final AiJobQueueRepository queueRepository;
    private final AiJobQueueProperties queueProperties;
    private final MeterRegistry meterRegistry;

    @Autowired
    public AiJobQueueService(
            AiJobQueueRepository queueRepository,
            AiJobQueueProperties queueProperties,
            @Autowired(required = false) MeterRegistry meterRegistry) {
        this.queueRepository = queueRepository;
        this.queueProperties = queueProperties;
        this.meterRegistry = meterRegistry;
    }

    /**
     * Enqueues a one-shot AI job if no row already exists for {@code (caseId, jobType)}.
     * Failures are caught and metered so caller callbacks are never blocked.
     *
     * @param caseId CCD case ID
     * @param caseTypeId CCD case type ID
     * @param jobType AI job type
     * @return {@code true} if a new job row was inserted
     */
    public boolean enqueueIfAbsent(String caseId, String caseTypeId, AiJobType jobType) {
        return enqueueInternal(caseId, caseTypeId, jobType, false);
    }

    /**
     * Enqueues an AI job or resets an existing {@code COMPLETED}/{@code FAILED} row back to
     * {@code PENDING} (leaving any active {@code PENDING}/{@code PROCESSING} job untouched).
     * Failures are caught and metered so caller callbacks are never blocked.
     *
     * @param caseId CCD case ID
     * @param caseTypeId CCD case type ID
     * @param jobType AI job type
     * @return {@code true} if a row was inserted or reset to {@code PENDING}
     */
    public boolean enqueueOrRequeueTerminal(String caseId, String caseTypeId, AiJobType jobType) {
        return enqueueInternal(caseId, caseTypeId, jobType, true);
    }

    private boolean enqueueInternal(String caseId, String caseTypeId, AiJobType jobType, boolean requeueTerminal) {
        if (jobType == null || !queueProperties.isEnabled()) {
            log.warn("AI job queue is disabled or jobType is null for case {}; skipping enqueue.", caseId);
            return false;
        }
        Long caseReference = parseCaseReference(caseId);
        if (caseReference == null || StringUtils.isBlank(caseTypeId)) {
            log.warn("Cannot enqueue AI {} job for case {}: invalid caseReference or blank caseTypeId",
                    jobType, caseId);
            return false;
        }
        try {
            int affected = requeueTerminal
                    ? queueRepository.enqueueOrRequeueTerminal(caseReference, jobType.name(), caseTypeId, Instant.now())
                    : queueRepository.enqueueIfAbsent(caseReference, jobType.name(), caseTypeId, Instant.now());
            if (affected > 0) {
                recordMetric("et.ai.queue.enqueued", jobType);
                log.info("Enqueued background AI {} job for case {}", jobType, caseId);
                return true;
            }
            log.info("AI {} queue job already exists for case {}, skipping duplicate enqueue.", jobType, caseId);
            return false;
        } catch (Exception ex) {
            recordMetric("et.ai.queue.enqueue_failed", jobType);
            log.error("Failed to enqueue background AI {} job for case {}; "
                    + "caller flow will continue without automated processing: {}", jobType, caseId, ex.getMessage(),
                    ex);
            return false;
        }
    }

    private void recordMetric(String metricName, AiJobType jobType) {
        if (meterRegistry != null) {
            meterRegistry.counter(metricName, JOB_TYPE_TAG, jobType.getMetricTag()).increment();
        }
    }

    private Long parseCaseReference(String caseId) {
        if (StringUtils.isBlank(caseId)) {
            return null;
        }
        try {
            return Long.parseLong(caseId.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
