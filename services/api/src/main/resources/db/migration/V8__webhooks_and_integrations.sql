-- Phase 8 Flyway Migration: Integrations, Signed Webhooks, Outbox Events & Delivery Logs
-- Compatible with PostgreSQL 16/17+ and H2 MODE=PostgreSQL.

CREATE TABLE integrations (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    name VARCHAR(120) NOT NULL,
    connector_type VARCHAR(40) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    endpoint_url VARCHAR(1024) NOT NULL,
    subscribed_events_json TEXT NOT NULL DEFAULT '[]',
    secret_ciphertext TEXT NOT NULL,
    secret_last4 VARCHAR(8) NOT NULL,
    auth_header_name VARCHAR(64),
    auth_token_ciphertext TEXT,
    auth_token_last4 VARCHAR(8),
    config_json TEXT NOT NULL DEFAULT '{}',
    last_tested_at TIMESTAMP WITH TIME ZONE,
    last_test_status VARCHAR(32),
    last_test_message VARCHAR(255),
    last_delivery_at TIMESTAMP WITH TIME ZONE,
    last_delivery_status VARCHAR(32),
    created_by_user_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_integrations_org_status ON integrations (organization_id, status);
CREATE INDEX idx_integrations_org_created ON integrations (organization_id, created_at DESC);

CREATE TABLE webhook_events (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    event_type VARCHAR(64) NOT NULL,
    schema_version VARCHAR(32) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id UUID,
    actor_user_id UUID,
    payload_json TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_webhook_events_org_created ON webhook_events (organization_id, created_at DESC);

CREATE TABLE webhook_deliveries (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    integration_id UUID NOT NULL REFERENCES integrations(id),
    webhook_event_id UUID NOT NULL REFERENCES webhook_events(id),
    event_type VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_attempt_at TIMESTAMP WITH TIME ZONE,
    last_http_status INTEGER,
    last_latency_ms INTEGER,
    response_category VARCHAR(64),
    safe_error_message VARCHAR(255),
    replayed_from_delivery_id UUID REFERENCES webhook_deliveries(id),
    replay_count INTEGER NOT NULL DEFAULT 0,
    delivered_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_webhook_deliveries_queue ON webhook_deliveries (status, next_attempt_at ASC, created_at ASC);
CREATE INDEX idx_webhook_deliveries_org_created ON webhook_deliveries (organization_id, created_at DESC);
CREATE INDEX idx_webhook_deliveries_org_integration ON webhook_deliveries (organization_id, integration_id, created_at DESC);

CREATE TABLE webhook_delivery_attempts (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    delivery_id UUID NOT NULL REFERENCES webhook_deliveries(id),
    attempt_number INTEGER NOT NULL,
    is_replay BOOLEAN NOT NULL DEFAULT FALSE,
    http_status INTEGER,
    latency_ms INTEGER,
    response_category VARCHAR(64) NOT NULL,
    safe_diagnostic VARCHAR(255),
    attempted_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_webhook_attempts_delivery ON webhook_delivery_attempts (delivery_id, attempted_at DESC);
