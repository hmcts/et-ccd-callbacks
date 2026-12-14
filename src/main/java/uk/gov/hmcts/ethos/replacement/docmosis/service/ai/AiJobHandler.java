package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;

/**
 * Contract for asynchronous AI job handlers automatically discovered by {@link AiJobQueueProcessor}.
 */
public interface AiJobHandler {

    /**
     * Returns the unique {@link AiJobType} owned by this handler.
     *
     * @return job type handled by this bean
     */
    AiJobType getJobType();

    /**
     * Processes a locked job from {@code public.ai_job_queue}.
     *
     * @param caseReference numeric CCD case reference
     * @param caseTypeId CCD case type ID (e.g. {@code ET_EnglandWales}, {@code ET_Scotland})
     * @return {@code true} if the job completed (or was intentionally skipped),
     *     {@code false} if processing failed and should be retried
     */
    boolean process(long caseReference, String caseTypeId);
}
