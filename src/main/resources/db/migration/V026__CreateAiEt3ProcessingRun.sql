CREATE TABLE IF NOT EXISTS public.ai_et3_processing_run (
    run_id VARCHAR(36) PRIMARY KEY,
    case_reference BIGINT NOT NULL
        REFERENCES ccd.case_data(reference) ON DELETE CASCADE,
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL,
    prompt_version VARCHAR(100) NOT NULL,
    provider VARCHAR(50) NOT NULL,
    model VARCHAR(200),
    report_json TEXT NOT NULL,
    decision_json TEXT
);

CREATE INDEX IF NOT EXISTS idx_ai_et3_processing_run_case_recorded
    ON public.ai_et3_processing_run (case_reference, recorded_at);
