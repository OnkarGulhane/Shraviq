package com.callos.platform.integrations;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Integration catalog, canonical R-02 webhook event descriptors, Zoho Flow / connector payload
 * formatting, and signature verification developer documentation (INT-001, INT-007, INT-014, TBD-016).
 */
@Service
public class IntegrationCatalogService {

    public static final String EVENT_CALL_CREATED = "call.created";
    public static final String EVENT_CALL_UPDATED = "call.updated";
    public static final String EVENT_LEAD_STATUS_CHANGED = "lead.status_changed";
    public static final String EVENT_FOLLOWUP_CREATED = "followup.created";
    public static final String EVENT_OPPORTUNITY_STATUS_CHANGED = "opportunity.status_changed";
    public static final String EVENT_TRANSCRIPT_COMPLETED = "transcript.completed";

    public static final Set<String> CANONICAL_EVENT_TYPES = Set.of(
            EVENT_CALL_CREATED,
            EVENT_CALL_UPDATED,
            EVENT_LEAD_STATUS_CHANGED,
            EVENT_FOLLOWUP_CREATED,
            EVENT_OPPORTUNITY_STATUS_CHANGED,
            EVENT_TRANSCRIPT_COMPLETED);

    private static final List<CatalogEntry> CATALOG = List.of(
            new CatalogEntry(
                    IntegrationConnectorType.CUSTOM_WEBHOOK,
                    "Custom Signed HTTPS Webhook",
                    "CUSTOM",
                    "ACTIVE",
                    "P0",
                    "Send HMAC-SHA256 signed JSON business events to any HTTPS endpoint with bounded retries.",
                    "Paste your public HTTPS receiver URL, select events, copy the one-time whsec_ signing secret, and verify X-CallOS-Signature.",
                    false),
            new CatalogEntry(
                    IntegrationConnectorType.ZOHO_CRM_FLOW,
                    "Zoho CRM (via Zoho Flow)",
                    "CRM",
                    "ACTIVE",
                    "P1",
                    "Primary prebuilt CRM connector (TBD-016). Maps Shraviq/CallOS events to Zoho Flow webhook triggers with Zoho module routing hints.",
                    "Create a Webhook Trigger in Zoho Flow, paste the Zoho Flow HTTPS URL here, optionally add your target Zoho module in config, and test.",
                    true),
            new CatalogEntry(
                    IntegrationConnectorType.ZAPIER,
                    "Zapier Webhooks",
                    "AUTOMATION",
                    "ACTIVE",
                    "P1",
                    "Trigger Zapier Catch Hook workflows when calls, follow-ups, transcripts, or deals change.",
                    "In Zapier choose Webhooks by Zapier -> Catch Hook, copy the HTTPS hook URL, and subscribe to desired events.",
                    false),
            new CatalogEntry(
                    IntegrationConnectorType.PABBLY_CONNECT,
                    "Pabbly Connect",
                    "AUTOMATION",
                    "ACTIVE",
                    "P1",
                    "Route SMB sales call events and deal closures into Pabbly Connect multi-step workflows.",
                    "Create a Pabbly Connect Webhook trigger, copy the generated HTTPS endpoint, and click Test Connection.",
                    false),
            new CatalogEntry(
                    IntegrationConnectorType.MAKE,
                    "Make (Integromat)",
                    "AUTOMATION",
                    "ACTIVE",
                    "P1",
                    "Send structured real-time call, CRM, and transcript payloads to Make custom webhook scenarios.",
                    "Add a Webhooks -> Custom webhook module in Make, paste the HTTPS URL, and verify signature headers in your router.",
                    false),
            new CatalogEntry(
                    IntegrationConnectorType.LEADSQUARED,
                    "LeadSquared CRM",
                    "CRM",
                    "WEBHOOK_BRIDGE",
                    "P1",
                    "Forward call activity and lead stage transitions into LeadSquared via signed HTTPS webhook bridge.",
                    "Provide your HTTPS webhook listener URL and optional x-api-key auth header for LeadSquared ingestion.",
                    true),
            new CatalogEntry(
                    IntegrationConnectorType.ODOO,
                    "Odoo CRM",
                    "CRM",
                    "WEBHOOK_BRIDGE",
                    "P1",
                    "Sync call logs, notes, and opportunity milestones into Odoo automation webhooks.",
                    "Configure an Odoo Automated Action webhook URL over HTTPS and verify HMAC-SHA256 signatures before updating CRM leads.",
                    true),
            new CatalogEntry(
                    IntegrationConnectorType.B2B_BRICKS,
                    "B2B Bricks",
                    "CRM",
                    "WEBHOOK_BRIDGE",
                    "P1",
                    "Push qualified SMB sales calls and scheduled follow-ups into B2B Bricks pipelines.",
                    "Paste your B2B Bricks HTTPS webhook endpoint and optional Bearer header credential.",
                    true));

    private static final List<EventDescriptor> EVENT_DESCRIPTORS = List.of(
            new EventDescriptor(
                    EVENT_CALL_CREATED,
                    "Emitted when an enrolled device syncs a new CallEvent.",
                    "{\"eventId\":\"...\",\"eventType\":\"call.created\",\"schemaVersion\":\"2026-12-01\",\"data\":{\"callEventId\":\"...\",\"callType\":\"INCOMING\",\"durationSeconds\":65}}"),
            new EventDescriptor(
                    EVENT_CALL_UPDATED,
                    "Emitted when a CallEvent receives an audited amendment, contact link, or note.",
                    "{\"eventId\":\"...\",\"eventType\":\"call.updated\",\"schemaVersion\":\"2026-12-01\",\"data\":{\"callEventId\":\"...\",\"updateType\":\"AMENDMENT\"}}"),
            new EventDescriptor(
                    EVENT_LEAD_STATUS_CHANGED,
                    "Emitted when lead status transitions on a Contact or CallEvent.",
                    "{\"eventId\":\"...\",\"eventType\":\"lead.status_changed\",\"schemaVersion\":\"2026-12-01\",\"data\":{\"leadStatus\":\"Qualified\",\"entityType\":\"Contact\"}}"),
            new EventDescriptor(
                    EVENT_FOLLOWUP_CREATED,
                    "Emitted when a CRM Follow-up task is created (including human-approved AI follow-ups).",
                    "{\"eventId\":\"...\",\"eventType\":\"followup.created\",\"schemaVersion\":\"2026-12-01\",\"data\":{\"followUpId\":\"...\",\"title\":\"Send pricing\"}}"),
            new EventDescriptor(
                    EVENT_OPPORTUNITY_STATUS_CHANGED,
                    "Emitted when an Opportunity is created, updated, closed (WON/LOST), or reopened.",
                    "{\"eventId\":\"...\",\"eventType\":\"opportunity.status_changed\",\"schemaVersion\":\"2026-12-01\",\"data\":{\"opportunityId\":\"...\",\"status\":\"CLOSED_WON\"}}"),
            new EventDescriptor(
                    EVENT_TRANSCRIPT_COMPLETED,
                    "Emitted when asynchronous speech-to-text transcription completes cleanly.",
                    "{\"eventId\":\"...\",\"eventType\":\"transcript.completed\",\"schemaVersion\":\"2026-12-01\",\"data\":{\"recordingId\":\"...\",\"provider\":\"deepgram\",\"detectedLanguage\":\"en\"}}"));

    public List<CatalogEntry> listCatalog() {
        return CATALOG;
    }

    public List<EventDescriptor> listSupportedEvents() {
        return EVENT_DESCRIPTORS;
    }

    public String verificationGuideMarkdown() {
        return """
                1. Read `X-CallOS-Signature` (`t=<epochSeconds>,v1=<hexSignature>`) and raw JSON body bytes.
                2. Reject requests where `abs(nowEpoch - t) > 300` seconds to block replay attacks.
                3. Compute `expected = HMAC_SHA256(signingSecret, t + "." + rawBody)` as lowercase hex.
                4. Compare `expected` with `v1` using constant-time comparison (`crypto.timingSafeEqual` / `MessageDigest.isEqual`).
                """.strip();
    }

    public Map<String, Object> enrichEnvelopeForConnector(
            IntegrationEntity integration, Map<String, Object> canonicalEnvelope) {
        if (integration.getConnectorType() != IntegrationConnectorType.ZOHO_CRM_FLOW) {
            return canonicalEnvelope;
        }
        Map<String, Object> zohoEnvelope = new java.util.LinkedHashMap<>(canonicalEnvelope);
        zohoEnvelope.put("connector", "zoho_crm_flow");
        zohoEnvelope.put("zohoFlowSource", "callos_platform");
        return zohoEnvelope;
    }

    public record CatalogEntry(
            IntegrationConnectorType connectorType,
            String displayName,
            String category,
            String availability,
            String priority,
            String description,
            String setupInstructions,
            boolean supportsAuthHeader) {}

    public record EventDescriptor(
            String eventType, String description, String samplePayloadJson) {}
}
