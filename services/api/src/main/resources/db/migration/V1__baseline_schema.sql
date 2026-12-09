-- Phase 1 Flyway Migration Baseline
-- Validates migration pipeline on PostgreSQL and H2 PostgreSQL compatibility mode.

CREATE TABLE IF NOT EXISTS system_bootstrap (
    id VARCHAR(64) PRIMARY KEY,
    component VARCHAR(100) NOT NULL,
    schema_version VARCHAR(32) NOT NULL,
    initialized_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO system_bootstrap (id, component, schema_version)
SELECT 'phase-1-baseline', 'callos-api', 'V1'
WHERE NOT EXISTS (
    SELECT 1 FROM system_bootstrap WHERE id = 'phase-1-baseline'
);
