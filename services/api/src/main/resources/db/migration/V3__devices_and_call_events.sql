-- Phase 3 Flyway Migration: Device Enrollment, Credentials, Call Events & Amendments
-- Compatible with PostgreSQL 16+ and H2 MODE=PostgreSQL.

CREATE TABLE device_pairing_tokens (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    user_id UUID NOT NULL REFERENCES users(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE,
    created_by_user_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_pairing_tokens_org_user ON device_pairing_tokens (organization_id, user_id);

CREATE TABLE devices (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    user_id UUID NOT NULL REFERENCES users(id),
    app_device_id VARCHAR(128) NOT NULL,
    model VARCHAR(120) NOT NULL,
    os_version VARCHAR(64) NOT NULL,
    app_version VARCHAR(64) NOT NULL,
    recording_capable BOOLEAN NOT NULL DEFAULT FALSE,
    capability_notes VARCHAR(255),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    last_seen_at TIMESTAMP WITH TIME ZONE,
    last_sync_at TIMESTAMP WITH TIME ZONE,
    last_sync_error_category VARCHAR(64),
    last_sync_error_message VARCHAR(255),
    revoked_at TIMESTAMP WITH TIME ZONE,
    revoked_by_user_id UUID REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_devices_org_app_device UNIQUE (organization_id, app_device_id)
);

CREATE INDEX idx_devices_org_user ON devices (organization_id, user_id);
CREATE INDEX idx_devices_org_status ON devices (organization_id, status);

CREATE TABLE device_credentials (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    device_id UUID NOT NULL REFERENCES devices(id),
    credential_hash VARCHAR(64) NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    expires_at TIMESTAMP WITH TIME ZONE,
    revoked_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_device_creds_device_status ON device_credentials (device_id, status);

CREATE TABLE call_events (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    device_id UUID NOT NULL REFERENCES devices(id),
    employee_user_id UUID NOT NULL REFERENCES users(id),
    client_event_uuid UUID NOT NULL,
    call_type VARCHAR(32) NOT NULL,
    phone_original VARCHAR(64) NOT NULL,
    phone_normalized VARCHAR(32),
    event_timestamp TIMESTAMP WITH TIME ZONE NOT NULL,
    device_timezone_offset VARCHAR(16),
    duration_seconds INTEGER,
    sim_source VARCHAR(64),
    sync_source VARCHAR(32) NOT NULL DEFAULT 'ANDROID_WORKMANAGER',
    schema_version VARCHAR(16) NOT NULL DEFAULT '1.0',
    contact_id UUID,
    contact_name_snapshot VARCHAR(160),
    lead_status VARCHAR(64),
    deal_status VARCHAR(64),
    notes_preview VARCHAR(500),
    recording_available BOOLEAN NOT NULL DEFAULT FALSE,
    ingested_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_call_events_org_device_uuid UNIQUE (organization_id, device_id, client_event_uuid)
);

CREATE INDEX idx_call_events_org_ts ON call_events (organization_id, event_timestamp DESC);
CREATE INDEX idx_call_events_org_emp_ts ON call_events (organization_id, employee_user_id, event_timestamp DESC);
CREATE INDEX idx_call_events_org_phone ON call_events (organization_id, phone_normalized);

CREATE TABLE call_event_amendments (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    call_event_id UUID NOT NULL REFERENCES call_events(id),
    field_name VARCHAR(64) NOT NULL,
    previous_value VARCHAR(255),
    amended_value VARCHAR(255) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    amended_by_user_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_call_amendments_call ON call_event_amendments (organization_id, call_event_id, created_at DESC);
