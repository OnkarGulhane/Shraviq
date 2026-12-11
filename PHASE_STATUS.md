# CallOS Phase Status & Governance

> **Product Owner Rule:** Never begin a new phase (`Phase N+1`) without explicit Product Owner approval.
> **Governance Checklist (SRS Appendix C):** OpenAPI contracts, database migrations, automated unit & integration tests, and architecture/decision docs stay updated together in every phase.

---

## Current Phase Summary

| Phase | Scope | Status | Verification Evidence |
| :--- | :--- | :--- | :--- |
| **Phase 0** | Architecture, ADRs, Monorepo Skeleton, Governance Setup | **Completed** | ADRs recorded in [phase-0-decisions.md](docs/decisions/phase-0-decisions.md) & [system-architecture-and-adrs.md](docs/architecture/system-architecture-and-adrs.md) |
| **Phase 1** | Foundation, Health/Info Endpoints, Error Schema, Correlation IDs, Worker Mode, Staging Infra | **Completed** | Verified together in Phase 2/3/4 backend + frontend regression runs |
| **Phase 2** | Identity, Sessions, Multi-Org RBAC, Teams, Members, Invitations, Settings & Audit Logs | **Completed** | Re-verified in Phase 4 backend + frontend regression runs |
| **Phase 3** | Android Enrollment, Revocable Device Credentials, Idempotent Sync, Call Logs Table, Masking, CSV Export & Amendments | **Completed** | Re-verified in Phase 4 backend + frontend regression runs; Android SDK/CI configured in [ci.yml](.github/workflows/ci.yml) (`ANDROID_HOME` not present locally) |
| **Phase 4** | Contacts, Configurable Lead Statuses, Auto-Matching, Duplicates, Audited Merge, Notes, Follow-ups & Opportunities/Deals | **Completed** | **Backend:** `mvn -o clean verify` passed `70/70` tests (`0` failures/errors/skipped; `112` main & `29` test Java files; Spring Boot JAR packaged). **Frontend:** `npm run lint`, `npm run typecheck`, `npm test` (`11` files / `33` tests), `npm run build` (`20` routes) all exited `0`. |
| **Phase 5** | Reports, Excluded Phone Numbers & Asynchronous Export Jobs (`RPT-001`–`RPT-012`, `EXC-001`–`EXC-005`, `EXP-001`–`EXP-007`) | **Completed** | **Backend:** `mvn -o clean verify` passed `90/90` tests (`0` failures/errors/skipped; `132` main & `39` test Java files; `5` Flyway migrations validated; Spring Boot JAR built; includes Pre-Phase-6 R2 storage & `SKIP LOCKED` worker hardening). **Frontend:** `npm run lint`, `npm run typecheck`, `npm test` (`12` files / `38` tests), `npm run build` (`21` static routes) all exited `0`. |
| **Phase 6** | Call Recording Storage, Consent, Playback & Transcription Foundation (`REC-001`–`REC-012`, `AI-001`–`AI-008`) | **Completed** | **Backend:** `mvn -o clean verify` passed `100/100` tests (`0` failures/errors/skipped; `156` main & `44` test Java files; `6` Flyway migrations validated; Spring Boot JAR rebuilt). **Frontend:** `npm run lint`, `npm run typecheck`, `npm test` (`13` files / `42` tests), `npm run build` (`22` static routes) all exited `0`. |
| **Phase 7** | AI Call Summaries, Extracted Actions, Evaluation & Prompt-Injection Isolation (`AI-009`–`AI-017`, `ASEC-001`–`ASEC-008`) | **Completed** | **Backend (`services/api`):** `mvn -o clean verify` passed `108/108` tests (`0` failures/errors/skipped; `168` main & `48` test Java files; `7` Flyway migrations validated). **AI Service (`services/ai-service`):** `pytest -v` passed `6/6` tests. **Frontend (`apps/web`):** `lint`, `typecheck`, `test` (`13` files / `44` tests), `build` (`22` static routes) all exited `0`. |
| **Phase 8** | Outbound Signed Webhooks, Delivery Retries & CRM Connectors (`R-02`, `TBD-016`, `INT-001`–`INT-015`) | **Completed** | **Backend (`services/api`):** `mvn -o clean verify` passed `116/116` tests (`0` failures/errors/skipped; `197` main & `52` test Java files; `8` Flyway migrations validated). **AI Service (`services/ai-service`):** `pytest -v` passed `6/6` tests. **Frontend (`apps/web`):** `lint`, `typecheck`, `test` (`14` files / `47` tests), `build` (`23` static routes) all exited `0`. |
| **Phase 9** | Subscriptions, Billing, Plans & GST Invoicing (`BILL-001`–`BILL-015`, `TBD-014`, `TBD-015`) | **Completed** | **Backend (`services/api`):** `mvn -o clean verify` passed `122/122` tests (`0` failures/errors/skipped; `228` main & `55` test Java files; `9` Flyway migrations validated). **AI Service (`services/ai-service`):** `pytest -v` passed `6/6` tests. **Frontend (`apps/web`):** `lint`, `typecheck`, `test` (`15` files / `50` tests), `build` (`27/27` static pages across `25` routes) all exited `0`. |
| **Phase 10** | Production Hardening, Security/Load Review & Launch Readiness (`TBD-017`–`TBD-019`) | **Completed** | **Backend (`services/api`):** `mvn -o clean verify` passed `128/128` tests (`0` failures/errors/skipped; `241` main & `58` test Java files; `10` Flyway migrations validated). **AI Service (`services/ai-service`):** `pytest -v` passed `6/6` tests. **Frontend (`apps/web`):** `lint`, `typecheck`, `test` (`16` files / `53` tests), `build` (`27/27` static pages across `25` routes) all exited `0`. |
| **Phase 11** | Post-Launch Improvements, Enterprise Scale & Provider Portability | **Pending PO Approval** | Waiting for Product Owner permission & production GA metrics review |

---

## Phase 4 Deliverables & Exit Gates
- **Resolved Decisions (`ask_question`):**
  - `CRM-007`: Seed **`New`, `Contacted`, `Interested`, `Qualified`, `Not Interested`, `Converted`** per organization, with Owner/Admin (`SETTINGS_MANAGE`) customization enabled.
  - `DEAL-004`: Employees manage/close/reopen their own assigned deals; Managers control team deals; Owner/Admin control org-wide deals.
  - `CRM-005 / CRM-006` (`R-03` updated): Both P0 duplicate detection and P1 audited contact merge delivered together in Phase 4.
- **Database Migration (`V4__crm_contacts_followups_deals.sql`):**
  - Added `lead_statuses`, `contacts`, `contact_phones`, `contact_notes`, `follow_ups`, `contact_activity_events`, `opportunities`, `opportunity_status_history`, plus `call_events.next_follow_up_at` and `fk_call_events_contact` (validated via Flyway + Hibernate `validate`).
- **Backend (`services/api`) — `70/70` tests passing:**
  - `TenantAccessService` unifying org/team/own RBAC scope and phone masking across calls & CRM.
  - `LeadStatusService`, `ContactService`, `ContactCallMatcherImpl` (auto-matching synced calls & historical calls via E.164 normalization), `FollowUpService` (UTC storage + syncing `next_follow_up_at`), and `OpportunityService` (outcome validation, decimal currency, explicit `dateBasis`, single-source KPI metrics, close/reopen preserving history).
  - Phase 4 new backend test suites: `TenantAccessServiceTest` (2), `LeadStatusServiceTest` (3), `ContactServiceTest` (2), `FollowUpServiceTest` (1), `OpportunityServiceTest` (2), `Phase4CrmAndDealsIntegrationTest` (1).
- **Frontend (`apps/web`) — `33/33` tests passing across `11` files:**
  - `/contacts` ([page.tsx](apps/web/src/app/contacts/page.tsx)): multi-phone creation, custom Lead Status builder, duplicate detection + audited merge, notes, unified org-timezone timeline.
  - `/follow-ups` ([page.tsx](apps/web/src/app/follow-ups/page.tsx)): UTC->org-timezone scheduling, overdue detection, status lifecycle controls.
  - `/opportunities` ([page.tsx](apps/web/src/app/opportunities/page.tsx)): KPI cards, accessible distribution chart, date-basis filtering, call totals, Close Deal / Reopen Deal & immutable transition history drawer.
  - `/calls` ([page.tsx](apps/web/src/app/calls/page.tsx)): inline Call Detail actions to associate contacts, change lead status, add call notes, and schedule follow-ups.
- **Contract & Docs:**
  - Updated [openapi.yaml](packages/api-contracts/openapi.yaml) to `0.4.0-phase4`.

---

## Phase 5 Deliverables & Exit Gates
- **Resolved Decisions (`ask_question`):**
  - `TBD-007`: Approved reporting formulas in [domain-glossary-and-metrics.md](docs/product/domain-glossary-and-metrics.md) §4 (`Total Calls` excluding configured numbers, `Connected Calls` = `INCOMING`/`OUTGOING` with `duration > 0`, `Never Attended`, `Not Picked Up by Client`, `Unique Clients`, `Avg Connected Duration`, `Deal Conversion Rate = CLOSED_WON / (CLOSED_WON + CLOSED_LOST)`, and org-timezone working/non-working hours).
  - `TBD-020`: **CSV + XLSX** exports; synchronous HTTP attachment up to `1,000` rows, async queued `ExportJob` above `1,000` rows (hard cap `100,000` rows), backed by `StoragePort` (`ADR-005` / `ADR-010`).
  - `RPT-007`: Delivered both P0 (`Summary`, `Employee Summary`, `Call History`) and P1 (`Day-wise`, `Hourly`, `Monthly`, `Never Attended`, `Not Picked Up`, `Unique Clients`) tabs.
  - `EXC-001` / `EXC-003`: **Owner & Admin only** manage Excluded Phone Numbers, applied retroactively to Reports and report exports (`TBD-008`, `TBD-021`).
- **Database Migration (`V5__reports_excluded_numbers_and_exports.sql`):**
  - Added `excluded_phone_numbers` and `export_jobs` tables (validated via Flyway + Hibernate `validate`).
- **Backend (`services/api`) — `78/78` core Phase 5 tests passing (`90/90` with pre-Phase-6 R2 & `SKIP LOCKED` worker hardening):**
  - `StoragePort` + `LocalPrivateStorageAdapter` (path-traversal-guarded private storage), `ExcludedPhoneNumberService` (E.164 normalization + audit logs), `ReportsService` / `ReportsController` (timezone-aware analytics, working-hours windowing, RBAC scoping, phone masking), `TabularExportWriter` (CSV + zero-dependency JDK OpenXML `.xlsx` generator), `ExportService` + `ExportWorkerProcessor` / `ExportsController` (sync/async job lifecycle + token-scoped expiring download URLs), and `OpportunityService` conversion formula alignment (`TBD-007`).
  - Phase 5 new backend test suites: `ExcludedPhoneNumberServiceTest` (2), `ReportsServiceFormulaTest` (1), `LocalPrivateStorageAdapterTest` (1), `TabularExportWriterTest` (1), `ExportServiceTest` (2), `Phase5ReportsAndExportsIntegrationTest` (1).
- **Frontend (`apps/web`) — `38/38` tests passing across `12` files:**
  - Added `/reports` ([page.tsx](apps/web/src/app/reports/page.tsx)), navigation entry in [AppShell.tsx](apps/web/src/components/AppShell.tsx) and [dashboard/page.tsx](apps/web/src/app/dashboard/page.tsx), plus Phase 5 schemas/helpers in [api-client.ts](apps/web/src/lib/api-client.ts).
  - Added [ReportsPage.test.tsx](apps/web/src/app/reports/__tests__/ReportsPage.test.tsx) (`2` tests), updated [AppShell.test.tsx](apps/web/src/components/__tests__/AppShell.test.tsx), and extended [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`12` tests).
- **Contract & Docs:**
  - Updated [openapi.yaml](packages/api-contracts/openapi.yaml) to `0.5.0-phase5` (`56` paths, `26` schemas) and added `ADR-010` to [system-architecture-and-adrs.md](docs/architecture/system-architecture-and-adrs.md).

---

## Phase 6 Deliverables & Exit Gates
- **Resolved Decisions (`ask_question`):**
  - `TBD-004`: Org-level `recording_enabled` toggle, admin-editable `recording_consent_notice`, and mandatory per-upload/device `consent_attested = true` persisted with `consent_notice_snapshot`.
  - `TBD-006`: **Deepgram (STT)** + **OpenAI (LLM)** locked behind vendor-neutral `TranscriptionPort` (+ OpenAI Whisper & deterministic `mock` adapters).
  - Scope: Delivered full SRS Phase 6 (`REC-001`–`REC-012`, `AI-001`–`AI-008`).
- **Database Migration (`V6__recordings_and_transcription.sql`):**
  - Extended `organizations` with `recording_enabled`, `recording_consent_notice`, `recording_storage_quota_bytes`, `recording_retention_days`; added `recordings`, `transcription_jobs`, and `transcripts` tables (validated via Flyway + Hibernate `validate`).
- **Backend (`services/api`) — `100/100` tests passing:**
  - `AudioValidationService`, `RecordingService`, `RecordingsController`: source authorization (`USER_UPLOAD`, `AUTHORIZED_DEVICE_SYNC`, `ADMIN_IMPORT`), quota enforcement, MIME + binary header magic-byte + SHA-256 checksum checks, short-lived tokenized playback URLs (`Cache-Control: no-store`), `LEGAL_HOLD` retention & Owner/Admin deletion purging `StoragePort`.
  - `TranscriptionPort` + `MockTranscriptionAdapter` + `DeepgramTranscriptionAdapter` + `OpenAiWhisperTranscriptionAdapter`, `TranscriptionService`, `TranscriptionWorkerProcessor`, `TranscriptionsController`: SRS §10.1 state machine (`PENDING -> QUEUED -> PROCESSING -> COMPLETED | FAILED | NO_VOICE | CANCELLED`), duplicate active job guards + explicit `reprocess`, `FOR UPDATE SKIP LOCKED` worker claiming, bounded retries, verbatim `Transcript` separation (`AI-009`).
  - Phase 6 new backend test suites: `AudioValidationServiceTest` (2), `RecordingServiceTest` (2), `TranscriptionAdaptersTest` (3), `TranscriptionServiceTest` (2), `Phase6RecordingsAndTranscriptionIntegrationTest` (1).
- **Frontend (`apps/web`) — `42/42` tests passing across `13` files:**
  - Added `/recordings` ([page.tsx](apps/web/src/app/recordings/page.tsx)), updated [AppShell.tsx](apps/web/src/components/AppShell.tsx), [dashboard/page.tsx](apps/web/src/app/dashboard/page.tsx), [calls/page.tsx](apps/web/src/app/calls/page.tsx), [settings/page.tsx](apps/web/src/app/settings/page.tsx) (Call Recording Policy & Consent), and [api-client.ts](apps/web/src/lib/api-client.ts).
  - Added [RecordingsPage.test.tsx](apps/web/src/app/recordings/__tests__/RecordingsPage.test.tsx) (`3` tests), updated [AppShell.test.tsx](apps/web/src/components/__tests__/AppShell.test.tsx), and extended [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`13` tests).
- **Contract & Docs:**
  - Updated [openapi.yaml](packages/api-contracts/openapi.yaml) to `0.6.0-phase6` (`72` paths, `34` schemas) and added `ADR-011` to [system-architecture-and-adrs.md](docs/architecture/system-architecture-and-adrs.md).

---

## Phase 7 Deliverables & Exit Gates
- **Architecture & Prompt-Isolation Decisions (`ADR-012`):**
  - Strict separation of verbatim transcripts (`transcripts`, `aiGenerated=false`, `VERBATIM_TRANSCRIPT`) from structured AI interpretations (`call_ai_insights`, `aiGenerated=true`, `AI_GENERATED_INTERPRETATION`).
  - Zero autonomous CRM mutations (`ASEC-006`): AI suggestions create CRM Follow-ups only via explicit human approval (`POST /api/v1/recordings/{id}/insights/apply-follow-up` requiring `FOLLOWUPS_MANAGE` + `TRANSCRIPTS_READ`).
- **Database Migration (`V7__ai_call_insights.sql`):**
  - Added `call_ai_insights` referencing `organizations`, `recordings`, `transcription_jobs`, and `transcripts(id)` (`UNIQUE`), validated via Flyway + Hibernate `validate`.
- **AI Microservice (`services/ai-service`) — `6/6` tests passing:**
  - FastAPI + Pydantic v2 app (`/health`, `/internal/v1/insights/extract`) with internal service token validation, XML delimiter escaping, `tools=[]`/zero-function-calling OpenAI Chat Completions JSON-schema adapter, deterministic `mock` adapter, strict leakage filters rejecting unsafe/malformed payloads (`422`), and transcript-redacted logging (`ASEC-008`).
- **Backend (`services/api`) — `108/108` tests passing:**
  - `AiProperties`, `AiInsightStatus`, `CallAiInsightEntity`, `CallAiInsightRepository`, `AiInsightSecurityGuard`, `CallInsightsPort` (`MockCallInsightsAdapter`, `FastApiAiServiceAdapter`, `OpenAiCallInsightsAdapter`), `AiInsightsService`, `AiInsightsController`.
  - Auto-triggered post-transcription inside `TranscriptionService.processJob` without risking completed verbatim transcripts if AI extraction fails; cascading retention purge (`call_ai_insights` -> `transcripts` -> `StoragePort`) inside `RecordingService.deleteRecording`; `aiScore` and `aiInsightStatus` projected into `RecordingView`.
  - Phase 7 new backend suites (`+8` tests): `AiInsightSecurityGuardTest` (2), `AiInsightsAdaptersTest` (3), `AiInsightsServiceTest` (2), `Phase7AiInsightsIntegrationTest` (1).
- **Frontend (`apps/web`) — `44/44` tests passing across `13` files:**
  - Added Phase 7 Zod schemas (`AiInsightViewSchema`, `RecordingViewSchema` `aiScore`/`aiInsightStatus`) & API client helpers (`fetchAiInsightsForRecording`, `generateAiInsights`, `flagAiInsightInaccuracy`, `applyAiFollowUpSuggestion`).
  - Extended `/recordings` ([page.tsx](apps/web/src/app/recordings/page.tsx)) with `AI Score` column and a dedicated visually separated `AI Call Insights` viewer featuring quality score badge, topics/objections/commitments cards, explicit `Approve & Create Follow-up` controls, and `Flag Inaccuracy` workflow.
  - Extended [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`14` tests) and [RecordingsPage.test.tsx](apps/web/src/app/recordings/__tests__/RecordingsPage.test.tsx) (`4` tests).
- **Contract, CI & Infra:**
  - Updated [openapi.yaml](packages/api-contracts/openapi.yaml) to `0.7.0-phase7` (`76` paths, `37` schemas), added `ai-service` pytest job to [ci.yml](.github/workflows/ci.yml), and wired `AI_INSIGHTS_PROVIDER` config in `.env.example`, [render.yaml](infra/deployment/render.yaml), and `system-architecture-and-adrs.md` (`ADR-012`).

---

## Phase 8 Deliverables & Exit Gates
- **Resolved Decisions (`ask_question`):**
  - `TBD-016`: **Zoho CRM (via Zoho Flow)** selected as primary prebuilt CRM connector alongside automation webhook templates (**Zapier**, **Pabbly Connect**, **Make**) and **Custom Signed HTTPS Webhooks (`P0`)** (`LeadSquared`, `Odoo`, `B2B Bricks` represented in catalog).
  - `R-02`: All 6 canonical SRS business events enabled (`call.created`, `call.updated`, `lead.status_changed`, `followup.created`, `opportunity.status_changed`, `transcript.completed`).
- **Database Migration (`V8__webhooks_and_integrations.sql`):**
  - Added `integrations`, `webhook_events`, `webhook_deliveries`, and `webhook_delivery_attempts` (validated via Flyway + Hibernate `validate`).
- **Backend (`services/api`) — `116/116` tests passing:**
  - `IntegrationProperties`, `PlatformBusinessEvent`/`PlatformEventPublisher` (`com.callos.platform.events` avoiding circular module dependencies), `IntegrationCatalogService`, `WebhookDestinationValidator` (`INT-013` SSRF & DNS-rebinding protection blocking HTTP, localhost, private/link-local/CGNAT/metadata IPs, obfuscated literals), `WebhookSecretCrypto` (AES-256-GCM encrypted secrets returning plaintext only once on creation/rotation), `WebhookSignatureService` (`t=<epoch>,v1=<hex>` HMAC-SHA256 replay-protected signatures), `WebhookHttpClientPort` + `JdkWebhookHttpClientAdapter`, `WebhookOutboundDispatcher`, `IntegrationService`, `WebhookDeliveryService` (`FOR UPDATE SKIP LOCKED` claims, bounded exponential backoff + jitter retries, `DEAD_LETTER`, manual replay preserving attempt history), `WebhookEventListener`, `WebhookWorkerProcessor`, `IntegrationsController`, plus event hooks across `CallEventSyncService`, `CallLogService`, `ContactService`, `FollowUpService`, `OpportunityService`, and `TranscriptionService`.
  - Phase 8 new backend suites (`+8` tests): `WebhookDestinationValidatorTest` (2), `WebhookCryptoAndSignatureTest` (2), `WebhookDeliveryServiceTest` (3), `Phase8IntegrationsAndWebhooksIntegrationTest` (1).
- **Frontend (`apps/web`) — `47/47` tests passing across `14` files:**
  - Added `/integrations` ([page.tsx](apps/web/src/app/integrations/page.tsx)) with 4 health counters, `Connections` / `Delivery Log` / `Developers / API Reference` tabs, one-time signing secret reveal, test/pause/resume/rotate/disconnect actions, and manual replay controls; wired nav entries in [AppShell.tsx](apps/web/src/components/AppShell.tsx) and [dashboard/page.tsx](apps/web/src/app/dashboard/page.tsx).
  - Added [IntegrationsPage.test.tsx](apps/web/src/app/integrations/__tests__/IntegrationsPage.test.tsx) (`2` tests), updated [AppShell.test.tsx](apps/web/src/components/__tests__/AppShell.test.tsx), and extended [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`15` tests).
- **Contract & Docs:**
  - Updated [openapi.yaml](packages/api-contracts/openapi.yaml) to `0.8.0-phase8` (`87` paths, `50` schemas), added `ADR-013` to [system-architecture-and-adrs.md](docs/architecture/system-architecture-and-adrs.md), and updated `.env.example`, [render.yaml](infra/deployment/render.yaml), and `phase-0-decisions.md`.

---

## Phase 9 Deliverables & Exit Gates
- **Resolved Decisions (`ask_question`):**
  - `TBD-014`: **Razorpay** primary gateway adapter (`RazorpayPaymentProviderAdapter` behind `PaymentProviderPort` + deterministic `MockPaymentProviderAdapter` for CI/offline tests); **18% GST added on subtotal** (`9% CGST + 9% SGST` intra-state relative to supplier state `Maharashtra` / `MH` vs `18% IGST` inter-state, `HALF_UP` in integer paise), sequential `INV-YYYYMM-NNNNNN` invoices (`SAC 998314`), and server-verified HMAC webhook activation only (`BILL-014`).
  - `TBD-015`: Seeded `TRIAL` (`10` seats, `5 GB`, `300` mins), **`STARTER`** (`₹499`/seat/mo, `₹4,990`/seat/yr, `5 GB`, `300` mins/mo), **`GROWTH`** (`₹999`/seat/mo, `₹9,990`/seat/yr, `25 GB`, `1,500` mins/mo), capacity add-on packs (`ADDON_STORAGE_10GB` at `₹299/mo`, `ADDON_TRANSCRIPTION_500M` at `₹499/mo`), and **7-day grace period** (`PAST_DUE` -> `grace_until`) before blocking new capacity.
- **Database Migration (`V9__billing_subscriptions_and_invoices.sql`):**
  - Added `billing_plans`, `billing_addons`, `organization_subscriptions`, `payment_checkout_sessions`, `payment_transactions`, `billing_invoices`, and `billing_webhook_events` (validated via Flyway + Hibernate `validate`).
- **Backend (`services/api`) — `122/122` tests passing:**
  - `BillingProperties`, `SecurityConfig` permitting `/api/v1/billing/webhooks/**`, `EntitlementChecker` (`com.callos.platform.events` keeping zero circular dependencies) wired into `MemberAndInvitationService`, `RecordingService`, and `TranscriptionService` (`402` seat/storage/transcription entitlement limits + `409` downgrade conflict checks).
  - `PaymentProviderPort` (`MockPaymentProviderAdapter`, `RazorpayPaymentProviderAdapter`), `GstTaxCalculator`, zero-dependency PDF 1.4 `InvoicePdfGenerator` storing generated GST invoice PDFs in `StoragePort`, `BillingEntitlementService`, `BillingService`, and `BillingController` (`/api/v1/billing/{subscription,checkout,subscription/cancel,payments,invoices,invoices/{id}/download-url,invoices/{id}/download,webhooks/gateway}`).
  - Phase 9 new backend suites (`+6` tests): `BillingAdaptersAndEntitlementsTest` (`3`), `GstTaxCalculatorAndPdfTest` (`2`), `Phase9BillingAndInvoicesIntegrationTest` (`1`).
- **Frontend (`apps/web`) — `50/50` tests passing across `15` files:**
  - Added [BillingWorkspace.tsx](apps/web/src/components/BillingWorkspace.tsx) and routes `/billing`, `/billing/subscription`, `/billing/invoices`, `/billing/payments`; linked from [AppShell.tsx](apps/web/src/components/AppShell.tsx), [dashboard/page.tsx](apps/web/src/app/dashboard/page.tsx), and [settings/page.tsx](apps/web/src/app/settings/page.tsx) (`subscription` tab); added Zod schemas & GST invoice PDF blob downloader in [api-client.ts](apps/web/src/lib/api-client.ts).
  - Added [BillingWorkspace.test.tsx](apps/web/src/components/__tests__/BillingWorkspace.test.tsx) (`2` tests), updated [AppShell.test.tsx](apps/web/src/components/__tests__/AppShell.test.tsx), and extended [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`16` tests).
- **Contract & Docs:**
  - Updated [openapi.yaml](packages/api-contracts/openapi.yaml) to `0.9.0-phase9` (`95` paths, `60` schemas), added `ADR-014` to [system-architecture-and-adrs.md](docs/architecture/system-architecture-and-adrs.md), updated `.env.example`, [render.yaml](infra/deployment/render.yaml), `README.md`, `PHASE_STATUS.md`, and `phase-0-decisions.md`.

---

## Phase 10 Deliverables & Exit Gates
- **Resolved Decisions (`ask_question`):**
  - `TBD-017`: Standard B2B SaaS retention defaults (`Calls 36m / 1095d`, `Recordings/Transcripts/AI 180d`, `Async Exports 7d`, `Webhook Logs 90d`, `Audit Logs 365d`, `GST Invoices & Payments 8y` locked statutory hold) documented in [privacy-consent-retention-assumptions.md](docs/security/privacy-consent-retention-assumptions.md) and enforced on `organizations`.
  - `TBD-018`: SMB MVP Launch profile (`100` active orgs, `~1,500` users, `50,000` calls/day, `~100 RPS` sustained / `250 RPS` peak; API read `P95 <= 500 ms`, Reports `P95 <= 2,000 ms`).
  - `TBD-019`: Production `99.5%` availability target, `RPO <= 24h`, and `RTO <= 4h`.
- **Database Migration (`V10__production_hardening_retention_and_indexes.sql`):**
  - Extended `organizations` with `call_retention_days`, `export_retention_days`, `webhook_retention_days`, `audit_retention_days`; added `retention_purge_runs`, `rate_limit_counters`, and `7` composite query-plan indexes (`DATA-012`).
- **Backend (`services/api`) — `128/128` tests passing:**
  - Security & Startup Guardrails: `SecurityProperties`, `ProductionReadinessValidator` (fails fast in `staging`/`production` on dev secret fallbacks or `*` CORS), `SecurityConfig` hardened headers (`Permissions-Policy`, `X-Permitted-Cross-Domain-Policies`, optional HSTS), `RateLimitProperties`, and `JdbcDistributedRateLimiter` backed by PostgreSQL row locks (`rate_limit_counters`).
  - Observability & Retention: HikariCP pooling + HTTP gzip compression + `/actuator/metrics` exposure (`application.yml`), `OpsProperties`, `OpsMetricsBinder` (`callos.queue.pending`, `callos.webhooks.dead_letter.total`), `RetentionPurgeRunEntity`, `RetentionSweepService` (preserves `LEGAL_HOLD` recordings and statutory GST invoices), `RetentionWorkerProcessor`, `OpsDiagnosticsService`, and `OpsController` (`/api/v1/ops/{diagnostics,retention-policy,retention/sweep}`).
  - Phase 10 new backend suites (`+6` tests): `ProductionSecurityGuardTest` (`3`), `RetentionServiceTest` (`2`), `Phase10HardeningAndLoadBenchmarkTest` (`1` integration + P95 benchmark + `EXPLAIN` check).
- **Frontend (`apps/web`) — `53/53` tests passing across `16` files:**
  - Hardened CSP in [next.config.ts](apps/web/next.config.ts) (`object-src 'none'`, strips `'unsafe-eval'` in `NODE_ENV=production`, `X-DNS-Prefetch-Control: off`, `X-Permitted-Cross-Domain-Policies: none`); added [OpsRetentionPanel.tsx](apps/web/src/components/OpsRetentionPanel.tsx) tab inside `/settings` ([settings/page.tsx](apps/web/src/app/settings/page.tsx)) and Phase 10 Zod schemas/helpers in [api-client.ts](apps/web/src/lib/api-client.ts).
  - Added [OpsRetentionPanel.test.tsx](apps/web/src/components/__tests__/OpsRetentionPanel.test.tsx) (`2` tests) and extended [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`17` tests).
- **CI, Runbooks & Contract:**
  - Added `vulnerability-scan` (Trivy FS `CRITICAL`/`HIGH` SCA & misconfig scan) to [ci.yml](.github/workflows/ci.yml), created [threat-model-and-security-review.md](docs/operations/threat-model-and-security-review.md) and [production-runbook-dr-and-release.md](docs/operations/production-runbook-dr-and-release.md), added `ADR-015` to [system-architecture-and-adrs.md](docs/architecture/system-architecture-and-adrs.md), and updated [openapi.yaml](packages/api-contracts/openapi.yaml) (`0.10.0-phase10`, `98` paths, `68` schemas), `.env.example`, [render.yaml](infra/deployment/render.yaml), `infra/deployment/README.md`, `README.md`, `PHASE_STATUS.md`, and `progress.md`.

---

## Next Pending Step (Requires Explicit PO Approval)
1. **CI, DR Drill & External Sign-Offs:** Verify GitHub Actions CI on `OnkarGulhane/Shraviq` (`main`), replace `TBD-001` staging/prod custom domains, execute staging DB restore drill ([production-runbook-dr-and-release.md](docs/operations/production-runbook-dr-and-release.md)), & complete legal/CA review (`NFR-PRIV-007`).
2. **Product Owner Sign-Off** before starting **Phase 11 (Post-Launch Scaling & Provider Migration)**.
