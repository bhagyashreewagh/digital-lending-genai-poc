-- AI Extraction Service  -  initial schema
-- V1: extraction_jobs table

CREATE TABLE IF NOT EXISTS extraction_jobs (
    job_id                    VARCHAR(36)     NOT NULL PRIMARY KEY,
    application_id            VARCHAR(36)     NOT NULL,
    document_id               VARCHAR(36)     NOT NULL,
    status                    VARCHAR(32)     NOT NULL,
    self_reported_annual_income NUMERIC(15,2),
    self_reported_employer_name VARCHAR(255),
    extracted_data_json       JSONB,
    approved_data_json        JSONB,
    discrepancies_json        JSONB,
    initiated_by              VARCHAR(128),
    reviewed_by               VARCHAR(128),
    review_notes              VARCHAR(2000),
    error_message             TEXT,
    redaction_count           INTEGER         DEFAULT 0,
    created_at                TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    completed_at              TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_extraction_jobs_application ON extraction_jobs(application_id);
CREATE INDEX IF NOT EXISTS idx_extraction_jobs_status      ON extraction_jobs(status);
CREATE INDEX IF NOT EXISTS idx_extraction_jobs_document    ON extraction_jobs(document_id);

COMMENT ON TABLE extraction_jobs IS
    'Tracks each GenAI pay stub extraction job from initiation through human approval. '
    'No raw PII is stored  -  extracted_data_json contains the LLM output with names restored from '
    'in-memory redaction map. approved_data_json contains the loan-officer-approved final values '
    'forwarded to the Underwriting Service.';
