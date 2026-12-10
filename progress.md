# Shraviq (CallOS) — Project Progress, Technical Debt & Resume Tracker

- **Last Updated:** 2026-12-10 (19:48 IST)
- **Repository:** `OnkarGulhane/Shraviq` ([github.com/OnkarGulhane/Shraviq](https://github.com/OnkarGulhane/Shraviq))
- **Working Branch:** `main` (Phases 0–10 committed & synced)
- **Current Milestone:** **Phase 10 Completed** | **Next Gate:** **Launch Cutover / Phase 11 (Awaiting Product Owner Approval)**

---

## 1. Executive Summary

| Dimension | Current State |
| :--- | :--- |
| **Product / Scope** | AI-Powered Call Management & Conversation Intelligence Platform for Sales & Inside-Sales SMB Teams |
| **Completed Phases** | **Phases 0–10** (Foundation, Multi-Org RBAC Auth, Android Companion & Call Sync, CRM/Deals, Reports/Exports + R2 `StoragePort`, Recording Storage/Playback/Transcription, AI Call Insights & Prompt-Injection Isolation, Signed Webhooks & CRM Connectors, Subscriptions/Billing/GST Invoicing, and Production Hardening, Retention, Distributed Rate Limiting & DR Runbooks) |
| **Paused / Next Phase** | **Phase 11** — Post-Launch Scaling & Provider Portability (**Requires PO Sign-Off**) |
| **Backend Verification (`services/api`)** | **PASS** — `mvn.cmd -o clean verify` (`128/128` tests passing, `0` failures/errors/skipped, `241` main Java files, `58` test Java files, `10` Flyway migrations validated, JAR built) |
| **AI Service Verification (`services/ai-service`)** | **PASS** — `python -m pytest -v` (`6/6` tests passing, FastAPI + Pydantic v2 strict JSON & injection filter verification) |
| **Frontend Verification (`apps/web`)** | **PASS** — `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` (`16` test files / `53` tests passing), `npm.cmd run build` (`27/27` static pages across `25` routes) |
| **OpenAPI Contract (`packages/api-contracts`)** | **`0.10.0-phase10`** — `98` paths, `68` schemas (YAML syntax verified) |
| **Android Companion (`apps/android`)** | Implemented (`24` files); JVM unit tests wired in [ci.yml](.github/workflows/ci.yml) (`android` job); not run locally because `ANDROID_HOME` is absent on dev machine |

---

## 2. Phase-by-Phase Delivery Status

| Phase | Scope | Status | Key Deliverables & Artifacts |
| :--- | :--- | :--- | :--- |
| **Phase 0** | Architecture, ADRs, PRD/SRS, Governance | **Completed** | [PRD](docs/Call_Management_AI_Platform_PRD_Final_v2.md), [SRS](docs/Call_Management_AI_Platform_SRS_v1.0.md), [ADRs](docs/architecture/system-architecture-and-adrs.md) (`ADR-001`–`ADR-008`), [Glossary & Metrics](docs/product/domain-glossary-and-metrics.md), [Screen Flows](docs/product/screen-inventory-and-flows.md), [Privacy & Retention](docs/security/privacy-consent-retention-assumptions.md) |
| **Phase 1** | Foundation, Health/Info, Error Contract, Worker Mode, Infra | **Completed** | `V1__baseline_schema.sql`, correlation IDs, RFC-style JSON error envelopes, `/api/v1/system/{health,info}`, `/actuator/health/{liveness,readiness}`, `WorkerModeRunner`, Docker/Render blueprint, CI workflow |
| **Phase 2** | Identity, Sessions, Multi-Org RBAC, Teams, Invitations, Settings & Audit | **Completed** | `V2__identity_tenancy_audit.sql`, in-memory short-lived JWT + `HttpOnly` refresh cookie (`ADR-002`), org switching, teams, member invites, org working-hours & masking settings, audit logs |
| **Phase 3** | Android Companion, Device Pairing, Call Sync, Masking, CSV Export & Amendments | **Completed** | `V3__devices_and_call_events.sql`, revocable `dev_*` device tokens, idempotent `/api/v1/call-events/sync`, Kotlin companion (`apps/android`), `/calls` table with masking, column layout reset, amendments |
| **Phase 4** | Contacts, Lead Statuses, Auto-Matching, Duplicate Merge, Follow-ups & Deals | **Completed** | `V4__crm_contacts_followups_deals.sql`, `TenantAccessService`, E.164 auto-matching, custom Lead Statuses, duplicate detection + audited merge, UTC follow-ups, `Opportunity` close/reopen + immutable status history (`/contacts`, `/follow-ups`, `/opportunities`) |
| **Phase 5** | Analytics Reports, Excluded Phone Numbers & Sync/Async CSV/XLSX Exports | **Completed** | `V5__reports_excluded_numbers_and_exports.sql`, `StoragePort` + `LocalPrivateStorageAdapter`, Owner/Admin Excluded Numbers, org-timezone & working-hours `ReportsService`, `TabularExportWriter` (CSV + JDK OpenXML XLSX), sync (`<= 1,000` rows) & async (`> 1,000` to `100,000` rows) `ExportJob` lifecycle + expiring token download URLs, `/reports` P0+P1 tabs (`ADR-010`) |
| **Phase 6** | Call Recording Storage, Consent, Playback & Transcription Foundation | **Completed** | `V6__recordings_and_transcription.sql`, `AudioValidationService` (MIME + magic bytes + SHA-256), `RecordingService` (`USER_UPLOAD`/`AUTHORIZED_DEVICE_SYNC`/`ADMIN_IMPORT`, consent attestation, quotas, short-lived playback stream, `LEGAL_HOLD`), `TranscriptionPort` (`DeepgramTranscriptionAdapter`, `OpenAiWhisperTranscriptionAdapter`, `MockTranscriptionAdapter`), SRS §10.1 `TranscriptionService` + `SKIP LOCKED` worker, `/recordings` & `/settings` UI (`ADR-011`) |
| **Phase 7** | AI Call Summaries, Extracted Actions, Prompt-Injection Isolation & Quality Evals | **Completed** | `V7__ai_call_insights.sql`, FastAPI `services/ai-service` (`6/6` pytest), `AiInsightSecurityGuard`, `CallInsightsPort` (`Mock`/`FastApiAiService`/`OpenAi`), `AiInsightsService`/`Controller`, post-STT trigger, cascade delete, `/recordings` separated AI Insights UI & human-approved Follow-up (`ADR-012`) |
| **Phase 8** | Outbound Signed Webhooks, Delivery Retries & CRM Connectors | **Completed** | `V8__webhooks_and_integrations.sql`, SSRF & DNS-rebinding guard (`INT-013`), AES-256-GCM secret encryption (`INT-004`), HMAC-SHA256 signing (`INT-006/007`), `Zoho CRM (Zoho Flow)` + automation templates + Custom HTTPS Webhook, all 6 `R-02` event triggers, `FOR UPDATE SKIP LOCKED` retry/replay worker, `/integrations` UI (`ADR-013`) |
| **Phase 9** | Subscriptions, Entitlements, Payment Gateway & GST Invoicing | **Completed** | `V9__billing_subscriptions_and_invoices.sql`, Razorpay/Mock `PaymentProviderPort`, `GstTaxCalculator` (`9% CGST + 9% SGST` / `18% IGST` in paise), zero-dependency `InvoicePdfGenerator` backed by `StoragePort`, `EntitlementChecker` quotas across invites/storage/transcription + `7`-day grace period, HMAC-verified webhook activation (`BILL-014`), `/billing/{subscription,invoices,payments}` UI (`ADR-014`) |
| **Phase 10** | Production Hardening, Security/Load Review & Launch Readiness | **Completed** | `V10__production_hardening_retention_and_indexes.sql` (`7` composite indexes, `retention_purge_runs`, `rate_limit_counters`), `ProductionReadinessValidator`, `JdbcDistributedRateLimiter`, `RetentionSweepService` (preserves `LEGAL_HOLD` & `8`-yr GST invoices), `OpsMetricsBinder`, `OpsController`, `/settings` Data Retention & Ops UI, hardened CSP (`next.config.ts`), Trivy SCA CI scan, Threat Model & DR Runbooks (`ADR-015`) |
| **Phase 11** | Post-Launch Improvements, Enterprise Scale & Provider Portability | **Pending PO Approval** | Requires production usage telemetry, legal/CA sign-offs (`NFR-PRIV-007`), & PO sign-off |

---

## 3. Git History & Current Repository Footprint

### Phase 10 Changeset (Production Hardening, Retention, Distributed Rate Limiting & DR Runbooks)
- **Migration:** [V10__production_hardening_retention_and_indexes.sql](services/api/src/main/resources/db/migration/V10__production_hardening_retention_and_indexes.sql) (`organizations` retention columns, `retention_purge_runs`, `rate_limit_counters`, `7` composite indexes).
- **Backend (`services/api`):** `OpsProperties`, `SecurityProperties`, `RateLimitProperties`, `ProductionReadinessValidator`, `SecurityConfig` hardened headers, `JdbcDistributedRateLimiter`, `com.callos.platform.ops` (`RetentionPurgeRun*`, `RetentionSweepService`, `RetentionWorkerProcessor`, `OpsMetricsBinder`, `OpsDiagnosticsService`), `OpsController`, plus `3` Phase 10 suites (`+6` -> `128/128`).
- **Frontend (`apps/web`):** Hardened CSP ([next.config.ts](apps/web/next.config.ts)), [OpsRetentionPanel.tsx](apps/web/src/components/OpsRetentionPanel.tsx) & `/settings` `Data Retention & Ops` tab, [OpsRetentionPanel.test.tsx](apps/web/src/components/__tests__/OpsRetentionPanel.test.tsx) (`2` tests), [api-client.ts](apps/web/src/lib/api-client.ts) & [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`16` files / `53` tests, `27/27` static pages across `25` routes).
- **Contracts, CI & Runbooks:** `openapi.yaml` (`0.10.0-phase10`, `98` paths, `68` schemas), Trivy SCA job ([ci.yml](.github/workflows/ci.yml)), [threat-model-and-security-review.md](docs/operations/threat-model-and-security-review.md), [production-runbook-dr-and-release.md](docs/operations/production-runbook-dr-and-release.md), `ADR-015`, `TBD-017`–`TBD-019`, `.env.example`, `render.yaml`, `README.md`, `PHASE_STATUS.md`, `progress.md`.

### Phase 9 Changeset (Subscriptions, Billing & GST Invoicing)
- **Migration:** [V9__billing_subscriptions_and_invoices.sql](services/api/src/main/resources/db/migration/V9__billing_subscriptions_and_invoices.sql) (`billing_plans` `TRIAL`/`STARTER`/`GROWTH`, `billing_addons`, `organization_subscriptions`, `payment_checkout_sessions`, `payment_transactions`, `billing_invoices`, `billing_webhook_events`).
- **Backend (`services/api`):** `BillingProperties`, `SecurityConfig` webhook exemption, `EntitlementChecker` (`com.callos.platform.events`) wired into `MemberAndInvitationService`/`RecordingService`/`TranscriptionService`, `com.callos.platform.billing` (`PaymentProviderPort`, `RazorpayPaymentProviderAdapter`, `MockPaymentProviderAdapter`, `GstTaxCalculator`, `InvoicePdfGenerator`, `BillingEntitlementService`, `BillingService`), `BillingController`, plus `3` Phase 9 test suites (`+6` -> `122/122`).
- **Frontend (`apps/web`):** [BillingWorkspace.tsx](apps/web/src/components/BillingWorkspace.tsx) & `/billing/{,subscription,invoices,payments}`, [BillingWorkspace.test.tsx](apps/web/src/components/__tests__/BillingWorkspace.test.tsx) (`2` tests), `AppShell`/`dashboard`/`settings` links, [api-client.ts](apps/web/src/lib/api-client.ts) & [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`15` files / `50` tests, `27/27` static pages across `25` routes).
- **Contracts & Docs:** `openapi.yaml` (`0.9.0-phase9`, `95` paths, `60` schemas), `PHASE_STATUS.md`, `phase-0-decisions.md` (`TBD-014`, `TBD-015`), `system-architecture-and-adrs.md` (`ADR-014`), `.env.example`, `render.yaml`, `README.md`, `progress.md`.

### Phase 8 Changeset (Outbound Signed Webhooks & CRM Connectors)
- **Migration:** [V8__webhooks_and_integrations.sql](services/api/src/main/resources/db/migration/V8__webhooks_and_integrations.sql)
- **Backend (`services/api`):** `IntegrationProperties`, `com.callos.platform.events` (`PlatformBusinessEvent`, `PlatformEventPublisher`, `SpringPlatformEventPublisher`), `com.callos.platform.integrations` (`Integration*`, `WebhookDestinationValidator`, `WebhookSecretCrypto`, `WebhookSignatureService`, `WebhookHttpClientPort`, `JdkWebhookHttpClientAdapter`, `WebhookOutboundDispatcher`, `WebhookDeliveryService`, `WebhookEventListener`, `WebhookWorkerProcessor`), `IntegrationsController`, `R-02` triggers in `CallEventSyncService`/`CallLogService`/`ContactService`/`FollowUpService`/`OpportunityService`/`TranscriptionService`, plus `4` Phase 8 test suites (`+8` -> `116/116`).
- **Frontend (`apps/web`):** `/integrations` ([page.tsx](apps/web/src/app/integrations/page.tsx), [IntegrationsPage.test.tsx](apps/web/src/app/integrations/__tests__/IntegrationsPage.test.tsx)), `AppShell` & `dashboard` links, [api-client.ts](apps/web/src/lib/api-client.ts) & [api-client.test.ts](apps/web/src/lib/__tests__/api-client.test.ts) (`14` files / `47` tests, `23` static routes).
- **Contracts & Docs:** `openapi.yaml` (`0.8.0-phase8`, `87` paths, `50` schemas), `PHASE_STATUS.md`, `phase-0-decisions.md` (`TBD-016`), `system-architecture-and-adrs.md` (`ADR-013`), `.env.example`, `render.yaml`, `README.md`, `progress.md`.

### Prior Pushed History (`origin/main` through `d8836a0`)
- `d8836a0` — `chore(contracts,infra,docs): update OpenAPI 0.9.0, env/Render config, README, and phase trackers`
- `3935ce1` — `feat(web): implement Phase 8 integrations and Phase 9 billing/GST invoice workspaces`
- `afa8158` — `feat(api,db): implement Phase 9 billing, Razorpay adapter, GST invoices, entitlements, and V9 migration`
- `e120581` — `feat(api,db): implement Phase 8 outbound signed webhooks, CRM connectors, and V8 migration`
- `db2b0af` — `chore(contracts,ci,docs): update OpenAPI 0.7.0, CI pipeline, Render blueprint, and trackers`

---

## 4. Resolved Decisions vs. Open Decisions (`TBD` Register)

### Key Locked Decisions (Phases 0–5)
- **Target Segment & Launch Scope:** Sales & inside-sales SMB teams (`PRD Q1`); MVP launch metadata-first + user-uploaded recordings before OEM device capture (`TBD-002`, `TBD-003`); English transcription first (`TBD-005`).
- **Infra & Security Architecture:** Modular monolith (`ADR-001`), memory access JWT + `HttpOnly` refresh cookie (`ADR-002`), PostgreSQL transactional outbox first (`TBD-010`, `ADR-004`), Cloudflare R2 target via `StoragePort` (`TBD-011`, `ADR-005`), Render Managed PostgreSQL (`TBD-012`), Resend behind `EmailPort` (`TBD-013`).
- **Domain Rules:** Phone masking (`******3210`) for Employees/Managers when enabled (`CALL-016`), seeded customizable Lead Statuses (`CRM-007`), Phase 4 P0+P1 duplicate detection & audited merge (`R-03`), scope-based deal close/reopen (`DEAL-004`).
- **Phase 5 Rules:** Approved metric formulas (`TBD-007`), schedule-based working hours in org timezone (`TBD-022`), CSV + XLSX sync (`<= 1,000`) / async (`> 1,000`–`100,000`) exports (`TBD-020`), Owner/Admin-only exclusions scoped to Reports & report exports (`EXC-001`, `EXC-003`, `TBD-008`, `TBD-021`).

- **Phase 6 Rules (`TBD-004`, `TBD-006`, `ADR-011`):** Org-level `recordingEnabled` toggle, admin-editable `recordingConsentNotice`, mandatory per-upload/device `consentAttested = true` with snapshot, **Deepgram (STT) + OpenAI (LLM)** vendor lock behind `TranscriptionPort` (+ Whisper & mock adapters), SRS §10.1 transcription job lifecycle, verbatim transcript separation (`AI-009`).

### Open Inputs Needed Before Subsequent Phases

| ID | Topic | Blocking Phase | Current Status |
| :--- | :--- | :--- | :--- |
| **`TBD-004`, `TBD-006`** | Recording consent & STT/LLM vendors | **Phase 6 / 7** | **Approved by PO (2026-12-10)** — External legal copy review before Phase 10 compliance claims |
| **`TBD-001`** | Final product domain/brand (`app.<domain>`, `api.<domain>`) | Launch | Using repo `Shraviq` / code slug `callos` |
| **`TBD-016`** | First prebuilt CRM connector | Phase 8 | **Approved by PO (2026-12-10)** — `ZOHO_CRM_FLOW` + automation webhook templates + Custom HTTPS Webhooks |
| **`TBD-014`, `TBD-015`** | Payment gateway, GST/tax rules, plan quotas/pricing | Phase 9 | **Approved by PO (2026-12-10)** — Razorpay (`PaymentProviderPort`), 18% GST (`CGST+SGST`/`IGST`), `STARTER`/`GROWTH` + add-ons + `7`-day grace period |
| **`TBD-017`–`TBD-019`** | Data retention periods, load profile, availability/RTO/RPO | Phase 10 | **Approved by PO (2026-12-10)** — Standard SaaS defaults (`Calls 36m`, `Audio/AI 180d`, `Exports 7d`, `Webhooks 90d`, `Audit 365d`, `GST Invoices 8y`), SMB profile (`100` orgs / `50k` calls/day / `P95<=500ms`), `99.5%` / `RPO<=24h` / `RTO<=4h` |

---

## 5. Technical Debt & Known Risks Register

| Status / Severity | Component / Area | Observation & Evidence | Impact / Action |
| :--- | :--- | :--- | :--- |
| **Resolved** | Private Object Storage ([S3CompatibleStorageAdapter.java](services/api/src/main/java/com/callos/platform/storage/S3CompatibleStorageAdapter.java)) | Implemented zero-dependency JDK SigV4 Cloudflare R2 / S3 adapter behind `StoragePort`, switchable via `app.storage.provider=r2|s3|local` with shared path-traversal validation (`StorageProperties`, `render.yaml`). | Ready for Phase 6 audio recordings and multi-instance staging; unit-tested (`8` new tests). |
| **Resolved** | Worker Job Claiming & Isolation ([ExportWorkerProcessor.java](services/api/src/main/java/com/callos/platform/exports/ExportWorkerProcessor.java)) | Implemented `FOR UPDATE SKIP LOCKED` atomic `claimQueuedJobIds` + per-job transaction execution and isolated `@Scheduled` polling to `--app.mode=worker` (or explicit `app.exports.scheduler-enabled=true`). | Prevents duplicate pickup across concurrent worker/API replicas; verified via unit + integration tests. |
| **Resolved** | Distributed Rate Limiter ([JdbcDistributedRateLimiter.java](services/api/src/main/java/com/callos/platform/security/JdbcDistributedRateLimiter.java)) | Added PostgreSQL `rate_limit_counters` row-locked `JdbcDistributedRateLimiter` behind `RateLimiterPort` (`app.rate-limit.provider=jdbc` in Render staging/prod). | Removes single-node ceiling across multi-instance stateless API replicas; Redis stays optional for Phase 11 ultra-high-RPS scale. |
| **Resolved** | Doc Hygiene ([README.md](README.md)) | Removed duplicate `### 5. Android Companion` section. | Clean documentation. |
| **Medium** | Report Aggregation Scaling ([ReportsService.java](services/api/src/main/java/com/callos/platform/reports/ReportsService.java)) | Evaluates org call events in JVM memory for guaranteed parity across UI & exports. | Move heavy aggregates to SQL / materialized views before Phase 10–11 enterprise volume (`TBD-018`). |
| **Medium** | Live PostgreSQL Integration Verification ([application-test.yml](services/api/src/main/resources/application-test.yml), [ci.yml](.github/workflows/ci.yml)) | Maven `verify` validates `V1`–`V7` + `SKIP LOCKED` on H2 `MODE=PostgreSQL`; local machine has PostgreSQL 17 (`psql.exe`) installed without Docker. | Smoke-test `local` profile against local PostgreSQL 17 or Render Staging PostgreSQL before cloud cutover. |
| **Medium** | Android Local SDK Verification (`apps/android`) | `ANDROID_HOME` absent locally; Android build/tests wired via GitHub Actions `android` job (`ci.yml`). | Verify CI run on GitHub Actions and physical devices (`TBD-002`). |
| **Resolved** | AI Orchestration Service (`services/ai-service`) | Implemented FastAPI + Pydantic v2 internal extractor (`/internal/v1/insights/extract`) with XML fencing, OpenAI strict JSON schema adapter, leakage filters, and `6/6` pytest tests (`ci.yml`). | Live OpenAI smoke check awaits `.env` `OPENAI_API_KEY` at deployment/staging. |

---

## 6. Verification Baseline Snapshot (Latest Observed)

- **Backend (`e:\callos\services\api`):**
  - Command: `mvn.cmd -f "e:\callos\services\api\pom.xml" -o clean verify`
  - Result: **`Tests run: 128, Failures: 0, Errors: 0, Skipped: 0`**, `241` main & `58` test Java files, Flyway validated `10` migrations (`V1`–`V10`), `BUILD SUCCESS`, Spring Boot JAR repackaged.
- **AI Microservice (`e:\callos\services\ai-service`):**
  - Command: `python -m pytest -v`
  - Result: **`6 passed`**, `0` warnings/failures (internal token auth, sales extraction, delimiter-escape/injection blocking, strict schema validation `422`, OpenAI JSON schema mock transport, transcript-redacted logging).
- **Frontend (`e:\callos\apps\web`):**
  - Commands: `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build`
  - Result: ESLint `0` warnings/errors, `tsc --noEmit` exit `0`, Vitest **`16` files / `53` tests passing**, Next.js production build **`27/27` static pages across `25` routes** built cleanly.
- **API Contract (`e:\callos\packages\api-contracts\openapi.yaml`):**
  - Python `yaml.safe_load` check passed: version `0.10.0-phase10`, `98` paths, `68` component schemas (plus `ci.yml` & `render.yaml` YAML validated).

---

## 7. Quick Resume Checklist

1. **GitHub CI & Launch Cutover Checks:** Verify GitHub Actions CI (including Trivy SCA & Gitleaks) for `OnkarGulhane/Shraviq` (`main`), set `TBD-001` custom domains, execute staging PostgreSQL backup/restore drill ([production-runbook-dr-and-release.md](docs/operations/production-runbook-dr-and-release.md)), and complete external legal/GST sign-offs (`NFR-PRIV-007`).
2. **Product Owner Approval for Phase 11:** Explicitly approve starting **Phase 11 (Post-Launch Scaling & Provider Portability)** when ready to resume after break.
