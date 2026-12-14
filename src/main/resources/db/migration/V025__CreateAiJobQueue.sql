CREATE TABLE IF NOT EXISTS public.ai_job_queue (
    case_reference BIGINT NOT NULL
        REFERENCES ccd.case_data(reference) ON DELETE CASCADE,
    job_type VARCHAR(100) NOT NULL,
    case_type_id VARCHAR(100) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMP WITH TIME ZONE,
    retry_count INTEGER NOT NULL DEFAULT 0,
    error_message TEXT,
    locked_until TIMESTAMP WITH TIME ZONE,
    locked_by VARCHAR(255),
    PRIMARY KEY (case_reference, job_type)
);

CREATE INDEX IF NOT EXISTS idx_ai_job_queue_status_locked
    ON public.ai_job_queue (job_type, status, locked_until);

CREATE INDEX IF NOT EXISTS idx_ai_job_queue_processed_at
    ON public.ai_job_queue (processed_at);
