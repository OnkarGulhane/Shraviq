-- Phase 5 Flyway Migration: Excluded Phone Numbers & Asynchronous Export Jobs
-- Compatible with PostgreSQL 16+ and H2 MODE=PostgreSQL.

CREATE TABLE excluded_phone_numbers (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    phone_original VARCHAR(64) NOT NULL,
    phone_normalized VARCHAR(32),
    reason VARCHAR(255),
    created_by_user_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_excluded_phones_org_norm ON excluded_phone_numbers (organization_id, phone_normalized);
CREATE INDEX idx_excluded_phones_org_orig ON excluded_phone_numbers (organization_id, phone_original);

CREATE TABLE export_jobs (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    requested_by_user_id UUID NOT NULL REFERENCES users(id),
    requested_by_role VARCHAR(32) NOT NULL,
    managed_team_ids_json TEXT NOT NULL DEFAULT '[]',
    export_type VARCHAR(40) NOT NULL,
    format VARCHAR(16) NOT NULL,
    filters_json TEXT NOT NULL DEFAULT '{}',
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    row_count INTEGER NOT NULL DEFAULT 0,
    file_name VARCHAR(200),
    content_type VARCHAR(120),
    storage_object_key VARCHAR(255),
    download_token_hash VARCHAR(64),
    error_category VARCHAR(64),
    error_message VARCHAR(255),
    expires_at TIMESTAMP WITH TIME ZONE,
    started_at TIMESTAMP WITH TIME ZONE,
    completed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_export_jobs_org_user ON export_jobs (organization_id, requested_by_user_id, created_at DESC);
CREATE INDEX idx_export_jobs_status ON export_jobs (status, created_at ASC);
