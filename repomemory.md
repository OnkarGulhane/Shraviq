# Shraviq (CallOS) — Agent Repository Memory & System Knowledge Context

- **Last Updated:** 2026-12-11
- **Repository:** `OnkarGulhane/Shraviq` (working code slug `callos`, `TBD-001` final brand/domains pending)
- **Active Baseline:** **Phases 0–10 Completed** | **OpenAPI:** `0.10.0-phase10` (`98` paths, `68` schemas)
- **Next Gate:** **Staging Cutover & Production Launch Gates** → **Phase 11 (Awaiting Explicit PO Approval)**

---

## 1. Architecture & Tech Stack

```text
Web Client (apps/web — Next.js 15 / React 19 / TypeScript, Vercel)
   │  HTTPS JSON /api/v1 (In-memory Access JWT + HttpOnly Refresh Cookie)
   ▼
Core Backend & Worker (services/api — Java 21 / Spring Boot 3.5.16 Modular Monolith, Render Docker)
   ├── --app.mode=api      (REST API, auth, RBAC, webhooks, billing, ops diagnostics; schedulers OFF)
   ├── --app.mode=worker   (FOR UPDATE SKIP LOCKED pollers: exports, STT, webhooks, retention)
   ├── PostgreSQL 16/17    (Flyway V1–V10, tenant-scoped by organization_id, rate_limit_counters)
   ├── Private StoragePort (LocalPrivateStorageAdapter / S3CompatibleStorageAdapter for Cloudflare R2)
   └── AI Service Port     (services/ai-service Python 3.12 FastAPI + Pydantic v2, or direct OpenAI)

Android Companion (apps/android — Kotlin / Room / WorkManager, Android 10–15 API 29–35)
   │  HTTPS JSON /api/v1 (Revocable dev_* bearer token via EncryptedSharedPreferences)
   └── Offline Room pending_call_events → idempotent batched sync (call metadata first)
```

### Core Port Abstractions (`ADR-001`, `ADR-004`–`ADR-015`)
- **Object Storage:** `StoragePort` (`LocalPrivateStorageAdapter`, zero-dependency SigV4 `S3CompatibleStorageAdapter` for Cloudflare R2/S3).
- **Email:** `EmailPort` (Mock / Resend HTTP adapter).
- **Transcription (STT):** `TranscriptionPort` (Mock / Deepgram / OpenAI Whisper).
- **AI Call Insights:** `CallInsightsPort` (Mock / `FastApiAiServiceAdapter` / `OpenAiCallInsightsAdapter`).
- **Billing & Payments:** `PaymentProviderPort` (Mock / `RazorpayPaymentProviderAdapter`).
- **Rate Limiting:** `RateLimiterPort` (`InMemoryRateLimiter` / PostgreSQL row-locked `JdbcDistributedRateLimiter`).
- **Cross-Module Events & Entitlements (`com.callos.platform.events`):** `PlatformEventPublisher` and `EntitlementChecker` avoid circular dependencies across modules.

---

## 2. Security, Auth & Multi-Tenant Isolation

1. **Web Authentication (`ADR-002`):** Short-lived in-memory access JWT + `HttpOnly`, `Secure`, `SameSite` refresh cookie (`callos_refresh`) with token rotation and reuse detection. Exact-origin `CorsConfig` (`*` throws `IllegalStateException` on startup).
2. **Android Device Auth (`ADR-007`):** Single-use pairing tokens bind devices to `organization_id` + user; credentials (`dev_*`) are SHA-256 hashed via `TokenCryptoService` and encrypted on-device with AndroidX `MasterKey` (`EncryptedSharedPreferences`). Revoked devices fail immediately (`401`/`403`) and wipe local credentials.
3. **RBAC & Tenant Scope (`TBD-009`):** `TenantAccessService` and `RolePermissionPolicy` enforce `organization_id` isolation and `OWN` / `TEAM` / `ORG` scope (`Owner`, `Admin`, `Manager`, `Employee`, `Billing User`), plus `CALL-016` phone masking (`******3210`) for Employees and Managers when enabled.
4. **Prompt-Injection Isolation (`ADR-012`):** Verbatim `transcripts` (`aiGenerated=false`) stay strictly separate from `call_ai_insights` (`aiGenerated=true`). `services/ai-service` and `AiInsightSecurityGuard` fence untrusted transcript text in `<untrusted_transcript_data>`, run LLM calls with `tools=[]` (zero DB/shell/network access), validate strict Pydantic v2 JSON schemas (`422` on leakage), and require explicit human approval (`POST /api/v1/recordings/{id}/insights/apply-follow-up`) before creating CRM follow-ups.
5. **Outbound Webhooks & SSRF (`ADR-013`):** Signing secrets (`whsec_*`) and tokens are encrypted at rest with AES-256-GCM (`WebhookSecretCrypto`), signed with `X-CallOS-Signature: t=<epoch>,v1=<hex>`, and validated against HTTP, `localhost`, private/link-local/CGNAT/metadata IPs (`WebhookDestinationValidator`, including DNS resolution checks).
6. **Production Guardrails (`ADR-015`):** `ProductionReadinessValidator` blocks startup in `staging`/`production` if `JWT_SECRET`, `INTEGRATIONS_SECRET_ENCRYPTION_KEY`, `AI_INTERNAL_SERVICE_TOKEN` (when `ai-service`), `RAZORPAY_WEBHOOK_SECRET` (when `razorpay`), or `CORS_ALLOWED_ORIGINS` use dev placeholders, short secrets, or `*`. Web CSP in `apps/web/next.config.ts` disables `object-src`, `frame-ancestors`, and production `'unsafe-eval'`.

---

## 3. Codebase & Schema Map

### Backend (`services/api` — `241` main Java files, `58` test Java files)
- **Domain Packages (`com.callos.platform.*`):** `ai`, `api`, `audit`, `billing`, `calls`, `config`, `crm`, `deals`, `device`, `events`, `exports`, `identity`, `integrations`, `observability`, `ops`, `organization`, `recordings`, `reports`, `security`, `storage`, `transcription`, `worker`.
- **Flyway Migrations (`services/api/src/main/resources/db/migration/`):**
  - `V1__baseline_schema.sql` — Baseline schema setup
  - `V2__identity_tenancy_audit.sql` — Users, organizations, teams, memberships, invitations, tokens, audit logs
  - `V3__devices_and_call_events.sql` — Enrolled Android devices, credentials, immutable call events, amendments
  - `V4__crm_contacts_followups_deals.sql` — Lead statuses, contacts, phones, notes, follow-ups, timeline, opportunities, transition history
  - `V5__reports_excluded_numbers_and_exports.sql` — Excluded phone numbers (`Reports`-scoped), async `export_jobs`
  - `V6__recordings_and_transcription.sql` — Org recording consent/quota fields, `recordings`, `transcription_jobs`, `transcripts`
  - `V7__ai_call_insights.sql` — `call_ai_insights` (1:1 linked to immutable `transcripts`)
  - `V8__webhooks_and_integrations.sql` — `integrations`, `webhook_events`, `webhook_deliveries`, `webhook_delivery_attempts`
  - `V9__billing_subscriptions_and_invoices.sql` — Plans (`TRIAL`, `STARTER`, `GROWTH`), add-ons, subscriptions, checkouts, transactions, GST invoices, `billing_webhook_events`
  - `V10__production_hardening_retention_and_indexes.sql` — Org retention windows, `retention_purge_runs`, `rate_limit_counters`, `7` composite query-plan indexes

### Frontend (`apps/web` — `24` `page.tsx` routes, `16` test files)
- Routes: `/`, `/login`, `/register`, `/forgot-password`, `/reset-password`, `/accept-invite`, `/onboarding`, `/dashboard`, `/calls`, `/contacts`, `/follow-ups`, `/opportunities`, `/reports`, `/recordings`, `/integrations`, `/billing`, `/billing/subscription`, `/billing/invoices`, `/billing/payments`, `/org/employees`, `/org/teams`, `/org/devices`, `/org/audit`, `/settings`.

### AI Microservice & Android (`services/ai-service`, `apps/android`)
- `services/ai-service`: `app/{main,providers,schemas,security}.py`, `tests/test_ai_service.py` (`/health`, `/internal/v1/insights/extract` guarded by `X-Internal-Service-Token`).
- `apps/android`: `24` files implementing Room (`CallosDatabase`, `PendingCallEventDao`), `DeviceCredentialStore`, `CallSyncRepository`, `CallEventMapper`, `CallSyncWorker`, and Compose UI (`MainActivity`, `CompanionScreens`).

---

## 4. Locked Business Rules & Operational Targets

- **Target & MVP Boundaries (`TBD-002`–`TBD-006`):** SMB sales/inside-sales teams; Android metadata-first + user-uploaded recordings (no covert recording); English MVP STT/LLM via Deepgram + OpenAI.
- **Reports & Exclusions (`TBD-007`, `008`, `020`–`022`):** Schedule-based org-timezone working hours; Owner/Admin excluded numbers apply retroactively only to Reports & report exports; CSV/XLSX sync `<= 1,000` rows, async `> 1,000` up to `100,000` rows.
- **Integrations (`TBD-016`, `R-02`):** `ZOHO_CRM_FLOW`, automation templates (`ZAPIER`, `PABBLY_CONNECT`, `MAKE`), and `CUSTOM_WEBHOOK`; all 6 canonical events (`call.created`, `call.updated`, `lead.status_changed`, `followup.created`, `opportunity.status_changed`, `transcript.completed`).
- **Billing & GST (`TBD-014`, `TBD-015`):** Razorpay + 18% GST (`9% CGST + 9% SGST` relative to supplier state `Maharashtra` / `MH`, else `18% IGST` in integer paise), `INV-YYYYMM-NNNNNN` PDF 1.4 invoices, webhook-only activation (`BILL-014`), `STARTER` (`₹499/seat/mo`), `GROWTH` (`₹999/seat/mo`), add-ons, and `7`-day `PAST_DUE` grace period.
- **Retention & SLA (`TBD-017`–`TBD-019`):** Calls `1095d` (`36m`), Audio/Transcripts/AI `180d` (unless `LEGAL_HOLD`), Exports `7d`, Webhooks `90d`, Audit `365d`, GST Invoices/Payments `8y` locked; Launch profile `100` orgs / `~1,500` users / `50k` calls/day / `API P95 <= 500ms` / `Reports P95 <= 2000ms`; `99.5%` availability / `RPO <= 24h` / `RTO <= 4h`.

---

## 5. Verification Baseline, Technical Debt & Next Gates

- **Documented Verification Baseline (per `progress.md` & `PHASE_STATUS.md`):** Backend `128/128` (`mvn.cmd -o clean verify`), AI service `6/6` (`pytest -v`), Frontend `16` test files / `53` tests (`vitest`) + `lint` + `typecheck` + `27/27` Next.js static pages; OpenAPI `0.10.0-phase10` (`98` paths, `68` schemas) & YAML configs validated.
- **Known Technical Debt / Risks:**
  - `ReportsService` evaluates org call events in JVM memory (sufficient for SMB launch profile; migrate heavy aggregates to SQL/materialized views before Phase 11 enterprise scale).
  - Automated backend suite uses H2 `MODE=PostgreSQL`; live PostgreSQL 16/17 + Cloudflare R2 + Resend + Deepgram + OpenAI + Razorpay staging verification is required before production cutover.
  - `apps/android` requires CI / physical OEM matrix testing (`ANDROID_HOME` absent on local dev machine).
- **Pre-GA / Pre-Phase-11 Gates:**
  1. Replace `TBD-001` placeholder domains and seller GSTIN/company values; verify `render.yaml` secrets in Render Dashboard.
  2. Confirm GitHub Actions CI green (including Gitleaks & Trivy SCA) and execute staging PostgreSQL restore drill (`RTO <= 4h`).
  3. Complete external legal & CA sign-offs (`NFR-PRIV-007`) before advertising regulated compliance claims.
  4. Obtain explicit Product Owner approval before starting **Phase 11**.
