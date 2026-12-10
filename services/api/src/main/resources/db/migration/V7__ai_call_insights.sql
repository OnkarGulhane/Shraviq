-- Phase 7 Flyway Migration: AI Call Insights, Reproducibility Metadata & Inaccuracy Flags
-- Compatible with PostgreSQL 16/17+ and H2 MODE=PostgreSQL.

CREATE TABLE call_ai_insights (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    recording_id UUID NOT NULL REFERENCES recordings(id),
    transcription_job_id UUID NOT NULL REFERENCES transcription_jobs(id),
    transcript_id UUID NOT NULL UNIQUE REFERENCES transcripts(id),
    status VARCHAR(32) NOT NULL DEFAULT 'COMPLETED',
    summary_text TEXT,
    conversation_purpose VARCHAR(200),
    customer_intent VARCHAR(120),
    key_topics_json TEXT NOT NULL DEFAULT '[]',
    objections_json TEXT NOT NULL DEFAULT '[]',
    commitments_json TEXT NOT NULL DEFAULT '[]',
    suggested_next_steps_json TEXT NOT NULL DEFAULT '[]',
    score INTEGER,
    provider VARCHAR(40) NOT NULL,
    model_version VARCHAR(64) NOT NULL,
    prompt_template_version VARCHAR(64) NOT NULL,
    schema_version VARCHAR(32) NOT NULL,
    validation_passed BOOLEAN NOT NULL DEFAULT TRUE,
    failure_category VARCHAR(64),
    failure_message VARCHAR(255),
    flagged_inaccurate BOOLEAN NOT NULL DEFAULT FALSE,
    flag_reason VARCHAR(255),
    flagged_by_user_id UUID REFERENCES users(id),
    flagged_at TIMESTAMP WITH TIME ZONE,
    ai_generated BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_ai_insights_org_rec ON call_ai_insights (organization_id, recording_id, created_at DESC);
