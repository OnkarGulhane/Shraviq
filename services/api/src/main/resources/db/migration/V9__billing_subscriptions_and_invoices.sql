-- Phase 9 Flyway Migration: Plans, Add-ons, Subscriptions, Checkouts, Payments, GST Invoices & Webhook Ledger
-- Compatible with PostgreSQL 16/17+ and H2 MODE=PostgreSQL.

CREATE TABLE billing_plans (
    code VARCHAR(40) PRIMARY KEY,
    display_name VARCHAR(80) NOT NULL,
    description VARCHAR(255) NOT NULL,
    monthly_price_per_seat_paise BIGINT NOT NULL,
    annual_price_per_seat_paise BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    included_seats INTEGER NOT NULL,
    included_storage_bytes BIGINT NOT NULL,
    included_transcription_minutes INTEGER NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0
);

INSERT INTO billing_plans (
    code, display_name, description, monthly_price_per_seat_paise, annual_price_per_seat_paise,
    currency, included_seats, included_storage_bytes, included_transcription_minutes, active, sort_order
) VALUES
    ('TRIAL', 'Evaluation Trial', '14-day evaluation plan with core CRM, call sync, reports, and AI insights.',
     0, 0, 'INR', 10, 5368709120, 300, TRUE, 0),
    ('STARTER', 'Starter Plan', 'Per-seat plan with 5 GB shared audio storage and 300 monthly transcription minutes.',
     49900, 499000, 'INR', 1, 5368709120, 300, TRUE, 1),
    ('GROWTH', 'Growth Plan', 'Scale plan with 25 GB shared audio storage, 1,500 monthly transcription minutes, and webhooks.',
     99900, 999000, 'INR', 1, 26843545600, 1500, TRUE, 2);

CREATE TABLE billing_addons (
    code VARCHAR(48) PRIMARY KEY,
    display_name VARCHAR(80) NOT NULL,
    description VARCHAR(255) NOT NULL,
    addon_type VARCHAR(32) NOT NULL,
    monthly_price_paise BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    storage_delta_bytes BIGINT NOT NULL DEFAULT 0,
    transcription_minutes_delta INTEGER NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO billing_addons (
    code, display_name, description, addon_type, monthly_price_paise, currency,
    storage_delta_bytes, transcription_minutes_delta, active
) VALUES
    ('ADDON_STORAGE_10GB', 'Storage Pack +10 GB', 'Adds 10 GB private encrypted recording storage capacity.',
     'STORAGE', 29900, 'INR', 10737418240, 0, TRUE),
    ('ADDON_TRANSCRIPTION_500M', 'Transcription Pack +500 Mins', 'Adds 500 monthly AI speech-to-text transcription minutes.',
     'TRANSCRIPTION', 49900, 'INR', 0, 500, TRUE);

CREATE TABLE organization_subscriptions (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL UNIQUE REFERENCES organizations(id),
    plan_code VARCHAR(40) NOT NULL REFERENCES billing_plans(code),
    billing_cycle VARCHAR(16) NOT NULL DEFAULT 'MONTHLY',
    status VARCHAR(24) NOT NULL DEFAULT 'TRIALING',
    seat_limit INTEGER NOT NULL,
    base_storage_bytes BIGINT NOT NULL,
    addon_storage_bytes BIGINT NOT NULL DEFAULT 0,
    base_transcription_minutes INTEGER NOT NULL,
    addon_transcription_minutes INTEGER NOT NULL DEFAULT 0,
    current_period_start TIMESTAMP WITH TIME ZONE NOT NULL,
    current_period_end TIMESTAMP WITH TIME ZONE NOT NULL,
    grace_until TIMESTAMP WITH TIME ZONE,
    cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE,
    cancelled_at TIMESTAMP WITH TIME ZONE,
    provider_customer_ref VARCHAR(120),
    provider_subscription_ref VARCHAR(120),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE payment_checkout_sessions (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    initiated_by_user_id UUID NOT NULL REFERENCES users(id),
    checkout_type VARCHAR(32) NOT NULL,
    target_plan_code VARCHAR(40),
    target_billing_cycle VARCHAR(16),
    target_seat_count INTEGER,
    addon_code VARCHAR(48),
    addon_quantity INTEGER NOT NULL DEFAULT 1,
    subtotal_paise BIGINT NOT NULL,
    cgst_paise BIGINT NOT NULL DEFAULT 0,
    sgst_paise BIGINT NOT NULL DEFAULT 0,
    igst_paise BIGINT NOT NULL DEFAULT 0,
    tax_total_paise BIGINT NOT NULL DEFAULT 0,
    total_paise BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    provider VARCHAR(32) NOT NULL,
    provider_order_id VARCHAR(120) NOT NULL UNIQUE,
    status VARCHAR(24) NOT NULL DEFAULT 'CREATED',
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_checkout_org_created ON payment_checkout_sessions (organization_id, created_at DESC);

CREATE TABLE payment_transactions (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    checkout_session_id UUID REFERENCES payment_checkout_sessions(id),
    provider VARCHAR(32) NOT NULL,
    provider_payment_id VARCHAR(120) NOT NULL UNIQUE,
    provider_order_id VARCHAR(120),
    amount_paise BIGINT NOT NULL,
    refunded_paise BIGINT NOT NULL DEFAULT 0,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    payment_method VARCHAR(48),
    status VARCHAR(32) NOT NULL,
    failure_code VARCHAR(64),
    failure_reason VARCHAR(255),
    paid_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_payments_org_created ON payment_transactions (organization_id, created_at DESC);

CREATE TABLE billing_invoices (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    payment_transaction_id UUID REFERENCES payment_transactions(id),
    invoice_number VARCHAR(32) NOT NULL UNIQUE,
    invoice_month_key VARCHAR(6) NOT NULL,
    sequence_num INTEGER NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PAID',
    seller_legal_name VARCHAR(160) NOT NULL,
    seller_gstin VARCHAR(32) NOT NULL,
    seller_state VARCHAR(100) NOT NULL,
    buyer_name VARCHAR(160) NOT NULL,
    buyer_gstin VARCHAR(32),
    buyer_state VARCHAR(100),
    buyer_address VARCHAR(320),
    line_description VARCHAR(255) NOT NULL,
    sac_code VARCHAR(16) NOT NULL DEFAULT '998314',
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    subtotal_paise BIGINT NOT NULL,
    cgst_rate_bps INTEGER NOT NULL DEFAULT 0,
    cgst_paise BIGINT NOT NULL DEFAULT 0,
    sgst_rate_bps INTEGER NOT NULL DEFAULT 0,
    sgst_paise BIGINT NOT NULL DEFAULT 0,
    igst_rate_bps INTEGER NOT NULL DEFAULT 0,
    igst_paise BIGINT NOT NULL DEFAULT 0,
    tax_total_paise BIGINT NOT NULL DEFAULT 0,
    total_paise BIGINT NOT NULL,
    payment_method VARCHAR(48),
    pdf_storage_key VARCHAR(512),
    download_token_hash VARCHAR(64),
    download_token_expires_at TIMESTAMP WITH TIME ZONE,
    issued_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_invoices_org_issued ON billing_invoices (organization_id, issued_at DESC);

CREATE TABLE billing_webhook_events (
    id UUID PRIMARY KEY,
    provider VARCHAR(32) NOT NULL,
    provider_event_id VARCHAR(120) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    organization_id UUID,
    signature_verified BOOLEAN NOT NULL,
    processing_status VARCHAR(32) NOT NULL,
    payload_hash_sha256 VARCHAR(64) NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_billing_webhook_provider_event UNIQUE (provider, provider_event_id)
);
