CREATE TABLE IF NOT EXISTS public.ai_vetting_queue (
    case_reference BIGINT PRIMARY KEY
        REFERENCES ccd.case_data(reference) ON DELETE CASCADE,
    case_type_id VARCHAR(100) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMP WITH TIME ZONE,
    retry_count INTEGER NOT NULL DEFAULT 0,
    error_message TEXT,
    locked_until TIMESTAMP WITH TIME ZONE,
    locked_by VARCHAR(255)
);

CREATE INDEX IF NOT EXISTS idx_ai_vetting_queue_status_locked
    ON public.ai_vetting_queue (status, locked_until);

CREATE INDEX IF NOT EXISTS idx_ai_vetting_queue_processed_at
    ON public.ai_vetting_queue (processed_at);
