package uk.gov.hmcts.ethos.replacement.docmosis.domain.ai;

/**
 * Identifies the type of asynchronous AI job stored in {@code public.ai_job_queue}.
 * New AI features register an {@link uk.gov.hmcts.ethos.replacement.docmosis.service.ai.AiJobHandler}
 * for their corresponding enum constant.
 */
public enum AiJobType {

    ET1_VETTING("et1_vetting"),
    ET3_PROCESSING("et3_processing");

    private final String metricTag;

    AiJobType(String metricTag) {
        this.metricTag = metricTag;
    }

    public String getMetricTag() {
        return metricTag;
    }
}
