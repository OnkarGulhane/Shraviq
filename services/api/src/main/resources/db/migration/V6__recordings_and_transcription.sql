-- Phase 6 Flyway Migration: Call Recording Storage, Consent Policy, Retention & Transcription Jobs
-- Compatible with PostgreSQL 16/17+ and H2 MODE=PostgreSQL.

ALTER TABLE organizations
    ADD COLUMN recording_enabled BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE organizations
    ADD COLUMN recording_consent_notice VARCHAR(500) NOT NULL DEFAULT 'By uploading or attaching call audio, you confirm required participant notice and consent under organization policy.';

ALTER TABLE organizations
    ADD COLUMN recording_storage_quota_bytes BIGINT NOT NULL DEFAULT 1073741824;

ALTER TABLE organizations
    ADD COLUMN recording_retention_days INTEGER NOT NULL DEFAULT 180;

CREATE TABLE recordings (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    call_event_id UUID REFERENCES call_events(id),
    owner_user_id UUID NOT NULL REFERENCES users(id),
    uploaded_by_user_id UUID NOT NULL REFERENCES users(id),
    source_type VARCHAR(32) NOT NULL,
    source_device_id UUID REFERENCES devices(id),
    consent_attested BOOLEAN NOT NULL,
    consent_notice_snapshot VARCHAR(500) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING_UPLOAD',
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    size_bytes BIGINT NOT NULL,
    duration_seconds INTEGER,
    checksum_sha256 VARCHAR(64) NOT NULL,
    storage_object_key VARCHAR(255) NOT NULL,
    upload_token_hash VARCHAR(64),
    upload_token_expires_at TIMESTAMP WITH TIME ZONE,
    playback_token_hash VARCHAR(64),
    playback_token_expires_at TIMESTAMP WITH TIME ZONE,
    retention_state VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    retain_until TIMESTAMP WITH TIME ZONE,
    deleted_at TIMESTAMP WITH TIME ZONE,
    deleted_by_user_id UUID REFERENCES users(id),
    deletion_reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_recordings_org_created ON recordings (organization_id, created_at DESC);
CREATE INDEX idx_recordings_org_owner_created ON recordings (organization_id, owner_user_id, created_at DESC);
CREATE INDEX idx_recordings_org_call ON recordings (organization_id, call_event_id);
CREATE INDEX idx_recordings_org_status ON recordings (organization_id, status);

CREATE TABLE transcription_jobs (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    recording_id UUID NOT NULL REFERENCES recordings(id),
    requested_by_user_id UUID NOT NULL REFERENCES users(id),
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    language_code VARCHAR(16) NOT NULL DEFAULT 'en',
    provider VARCHAR(40) NOT NULL,
    model_version VARCHAR(64),
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 3,
    reprocess_of_job_id UUID REFERENCES transcription_jobs(id),
    failure_category VARCHAR(64),
    failure_message VARCHAR(255),
    started_at TIMESTAMP WITH TIME ZONE,
    completed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_transcription_jobs_org_rec ON transcription_jobs (organization_id, recording_id, created_at DESC);
CREATE INDEX idx_transcription_jobs_status ON transcription_jobs (status, created_at ASC);

CREATE TABLE transcripts (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    recording_id UUID NOT NULL REFERENCES recordings(id),
    transcription_job_id UUID NOT NULL UNIQUE REFERENCES transcription_jobs(id),
    transcript_text TEXT NOT NULL,
    segments_json TEXT NOT NULL DEFAULT '[]',
    detected_language VARCHAR(16) NOT NULL DEFAULT 'en',
    provider VARCHAR(40) NOT NULL,
    model_version VARCHAR(64) NOT NULL,
    confidence_score DOUBLE PRECISION,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_transcripts_org_rec ON transcripts (organization_id, recording_id, created_at DESC);
