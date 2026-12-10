-- Phase 10 Flyway Migration: Data Retention Governance, Distributed Rate-Limit Store & Query-Plan Composite Indexes
-- Compatible with PostgreSQL 16/17+ and H2 MODE=PostgreSQL (TBD-017, TBD-018, DATA-012).

ALTER TABLE organizations
    ADD COLUMN call_retention_days INTEGER NOT NULL DEFAULT 1095;

ALTER TABLE organizations
    ADD COLUMN export_retention_days INTEGER NOT NULL DEFAULT 7;

ALTER TABLE organizations
    ADD COLUMN webhook_retention_days INTEGER NOT NULL DEFAULT 90;

ALTER TABLE organizations
    ADD COLUMN audit_retention_days INTEGER NOT NULL DEFAULT 365;

CREATE TABLE retention_purge_runs (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    trigger_mode VARCHAR(24) NOT NULL,
    actor_user_id UUID REFERENCES users(id),
    purged_recordings INTEGER NOT NULL DEFAULT 0,
    purged_transcripts INTEGER NOT NULL DEFAULT 0,
    purged_insights INTEGER NOT NULL DEFAULT 0,
    purged_exports INTEGER NOT NULL DEFAULT 0,
    purged_webhook_deliveries INTEGER NOT NULL DEFAULT 0,
    purged_webhook_events INTEGER NOT NULL DEFAULT 0,
    skipped_legal_hold_recordings INTEGER NOT NULL DEFAULT 0,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    executed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_retention_runs_org_exec ON retention_purge_runs (organization_id, executed_at DESC);

CREATE TABLE rate_limit_counters (
    bucket_key VARCHAR(180) PRIMARY KEY,
    request_count INTEGER NOT NULL DEFAULT 0,
    window_start TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_rate_limit_expires ON rate_limit_counters (expires_at);

-- Composite indexes tuned for SMB launch load profile (100 orgs, 50k calls/day, ~100 RPS / 250 RPS peak)
CREATE INDEX idx_call_events_org_emp_type_ts ON call_events (organization_id, employee_user_id, call_type, event_timestamp DESC);
CREATE INDEX idx_recordings_retention_sweep ON recordings (organization_id, retention_state, retain_until);
CREATE INDEX idx_export_jobs_retention_cleanup ON export_jobs (status, expires_at);
CREATE INDEX idx_webhook_deliveries_retention ON webhook_deliveries (organization_id, status, updated_at);
CREATE INDEX idx_audit_logs_org_action_created ON audit_logs (organization_id, action, created_at DESC);
CREATE INDEX idx_ai_insights_org_status_created ON call_ai_insights (organization_id, status, created_at DESC);
CREATE INDEX idx_contacts_org_updated ON contacts (organization_id, updated_at DESC);
