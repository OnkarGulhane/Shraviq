package com.callos.platform.integrations;

/**
 * Supported catalog connectors covering P0 custom HTTPS webhooks, active TBD-016 Zoho Flow CRM
 * mapping, automation webhook templates, and roadmap CRM descriptors (INT-001, INT-014, TBD-016).
 */
public enum IntegrationConnectorType {
    CUSTOM_WEBHOOK,
    ZOHO_CRM_FLOW,
    ZAPIER,
    PABBLY_CONNECT,
    MAKE,
    LEADSQUARED,
    ODOO,
    B2B_BRICKS
}
