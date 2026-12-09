-- Phase 4 Flyway Migration: Contacts, Phones, Lead Statuses, Notes, Follow-ups & Opportunities/Deals
-- Compatible with PostgreSQL 16+ and H2 MODE=PostgreSQL.

CREATE TABLE lead_statuses (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    code VARCHAR(64) NOT NULL,
    label VARCHAR(80) NOT NULL,
    color_token VARCHAR(32) NOT NULL DEFAULT 'slate',
    sort_order INTEGER NOT NULL DEFAULT 0,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_lead_statuses_org_code UNIQUE (organization_id, code)
);

CREATE INDEX idx_lead_statuses_org_order ON lead_statuses (organization_id, sort_order ASC);

CREATE TABLE contacts (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    owner_user_id UUID REFERENCES users(id),
    full_name VARCHAR(160) NOT NULL,
    primary_phone_original VARCHAR(64),
    primary_phone_normalized VARCHAR(32),
    email VARCHAR(255),
    company VARCHAR(160),
    source VARCHAR(80),
    lead_status VARCHAR(64) NOT NULL DEFAULT 'NEW',
    tags_json TEXT NOT NULL DEFAULT '[]',
    custom_fields_json TEXT NOT NULL DEFAULT '{}',
    merged_into_contact_id UUID REFERENCES contacts(id),
    merged_at TIMESTAMP WITH TIME ZONE,
    merged_by_user_id UUID REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_contacts_org_name ON contacts (organization_id, full_name);
CREATE INDEX idx_contacts_org_owner ON contacts (organization_id, owner_user_id);
CREATE INDEX idx_contacts_org_norm_phone ON contacts (organization_id, primary_phone_normalized);
CREATE INDEX idx_contacts_org_lead_status ON contacts (organization_id, lead_status);

CREATE TABLE contact_phones (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    contact_id UUID NOT NULL REFERENCES contacts(id),
    label VARCHAR(40) NOT NULL DEFAULT 'MOBILE',
    phone_original VARCHAR(64) NOT NULL,
    phone_normalized VARCHAR(32),
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_contact_phones_org_contact ON contact_phones (organization_id, contact_id);
CREATE INDEX idx_contact_phones_org_norm ON contact_phones (organization_id, phone_normalized);

CREATE TABLE contact_notes (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    contact_id UUID REFERENCES contacts(id),
    call_event_id UUID REFERENCES call_events(id),
    author_user_id UUID NOT NULL REFERENCES users(id),
    body TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_contact_notes_org_contact ON contact_notes (organization_id, contact_id, created_at DESC);
CREATE INDEX idx_contact_notes_org_call ON contact_notes (organization_id, call_event_id, created_at DESC);

CREATE TABLE follow_ups (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    contact_id UUID REFERENCES contacts(id),
    call_event_id UUID REFERENCES call_events(id),
    owner_user_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(200) NOT NULL,
    notes VARCHAR(1000),
    due_at TIMESTAMP WITH TIME ZONE NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    completed_at TIMESTAMP WITH TIME ZONE,
    completed_by_user_id UUID REFERENCES users(id),
    created_by_user_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_follow_ups_org_owner_due ON follow_ups (organization_id, owner_user_id, status, due_at);
CREATE INDEX idx_follow_ups_org_contact_due ON follow_ups (organization_id, contact_id, due_at DESC);
CREATE INDEX idx_follow_ups_org_call ON follow_ups (organization_id, call_event_id, due_at DESC);

CREATE TABLE contact_activity_events (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    contact_id UUID NOT NULL REFERENCES contacts(id),
    actor_user_id UUID REFERENCES users(id),
    event_type VARCHAR(64) NOT NULL,
    summary VARCHAR(255) NOT NULL,
    details_json TEXT NOT NULL DEFAULT '{}',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_contact_activity_org_contact ON contact_activity_events (organization_id, contact_id, created_at DESC);

CREATE TABLE opportunities (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    contact_id UUID NOT NULL REFERENCES contacts(id),
    owner_user_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(200) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    amount NUMERIC(15, 2) NOT NULL DEFAULT 0.00,
    currency VARCHAR(8) NOT NULL DEFAULT 'INR',
    expected_close_date DATE,
    actual_close_at TIMESTAMP WITH TIME ZONE,
    close_reason VARCHAR(500),
    notes TEXT,
    close_count INTEGER NOT NULL DEFAULT 0,
    last_activity_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_opportunities_org_status_act ON opportunities (organization_id, status, last_activity_at DESC);
CREATE INDEX idx_opportunities_org_owner_status ON opportunities (organization_id, owner_user_id, status);
CREATE INDEX idx_opportunities_org_contact ON opportunities (organization_id, contact_id);

CREATE TABLE opportunity_status_history (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    opportunity_id UUID NOT NULL REFERENCES opportunities(id),
    previous_status VARCHAR(32),
    new_status VARCHAR(32) NOT NULL,
    reason VARCHAR(500),
    changed_by_user_id UUID NOT NULL REFERENCES users(id),
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_opp_history_org_opp ON opportunity_status_history (organization_id, opportunity_id, changed_at DESC);

ALTER TABLE call_events
    ADD COLUMN next_follow_up_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE call_events
    ADD CONSTRAINT fk_call_events_contact FOREIGN KEY (contact_id) REFERENCES contacts(id);

CREATE INDEX idx_call_events_org_contact ON call_events (organization_id, contact_id, event_timestamp DESC);
