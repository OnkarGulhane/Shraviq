# Shraviq (CallOS) — Project Progress, Technical Debt & Resume Tracker

**Last Updated:** 2026-12-10 (17:52 IST)  
**Repository:** `OnkarGulhane/Shraviq` ([github.com/OnkarGulhane/Shraviq](https://github.com/OnkarGulhane/Shraviq))  
**Working Branch:** `main` (`3ecb292` pushed through Pre-Phase-6 hardening; **Phases 6 & 7 completed locally — ready to commit & push**)  
**Current Milestone:** **Phase 7 Completed** | **Next Gate:** **Phase 8 (Awaiting Product Owner Approval)**

---

## 1. Executive Summary

| Dimension | Current State |
| :--- | :--- |
| **Product / Scope** | AI-Powered Call Management & Conversation Intelligence Platform for Sales & Inside-Sales SMB Teams |
| **Completed Phases** | **Phases 0–7** (Foundation, Multi-Org RBAC Auth, Android Companion & Call Sync, CRM/Deals, Reports/Exports + R2 `StoragePort`, Recording Storage/Playback/Transcription, and AI Call Insights & Prompt-Injection Isolation) |
| **Paused / Next Phase** | **Phase 8** — Outbound Signed Webhooks, Delivery Retries & CRM Connectors (`R-02`, `TBD-016` — **Requires PO Sign-Off**) |
| **Backend Verification (`services/api`)** | **PASS** — `mvn.cmd -o clean verify` (`108/108` tests passing, `0` failures/errors/skipped, `168` main Java files, `48` test Java files, `7` Flyway migrations validated, JAR built) |
| **AI Service Verification (`services/ai-service`)** | **PASS** — `python -m pytest -v` (`6/6` tests passing, FastAPI + Pydantic v2 strict JSON & injection filter verification) |
| **Frontend Verification (`apps/web`)** | **PASS** — `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` (`13` test files / `44` tests passing), `npm.cmd run build` (`22/22` static routes) |
| **OpenAPI Contract (`packages/api-contracts`)** | **`0.7.0-phase7`** — `76` paths, `37` schemas (YAML syntax verified) |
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
| **Phase 8** | Outbound Signed Webhooks, Delivery Retries & CRM Connectors | **Pending PO Approval** | Requires `TBD-016` prebuilt CRM connector choice & PO sign-off (`R-02`) |
| **Phase 9** | Subscriptions, Billing, Plans & GST Invoicing | **Planned** | Requires `TBD-014` (payment gateway/tax) and `TBD-015` (commercial plans/quotas) |
| **Phase 10–11** | Production Hardening, Load Testing, SLA/DR & Provider Scaling | **Planned** | Requires `TBD-017`–`TBD-019` (retention, load profile, availability/RTO/RPO) |

---

## 3. Git History & Current Repository Footprint

### Phases 6 & 7 Changeset (Uncommitted Local Workspace — Ready for Commit & Push)
- **Migrations:** [V6__recordings_and_transcription.sql](services/api/src/main/resources/db/migration/V6__recordings_and_transcription.sql), [V7__ai_call_insights.sql](services/api/src/main/resources/db/migration/V7__ai_call_insights.sql)
- **Backend (`services/api`):**
  - Phase 6: `RecordingProperties`, `TranscriptionProperties`, `Organization*` recording consent/quota policy, `CallEventEntity.setRecordingAvailable`, `Recording*`, `AudioValidationService`, `RecordingsController`, `TranscriptionPort`, `Deepgram`/`OpenAiWhisper`/`Mock` adapters, `Transcription*`, `TranscriptionsController`, plus `5` Phase 6 test suites (`+10` -> `100/100`).
  - Phase 7: `AiProperties`, `AiInsightStatus`, `CallAiInsightEntity`, `CallAiInsightRepository`, `AiInsightSecurityGuard`, `CallInsightsPort` (`Mock`/`FastApiAiService`/`OpenAi`), `AiInsightsService`, `AiInsightsController`, post-STT wiring in `TranscriptionService`, cascade cleanup & `aiScore`/`aiInsightStatus` projection in `RecordingService`, plus `4` Phase 7 test suites (`+8` -> `108/108`).
- **AI Microservice (`services/ai-service`):** FastAPI + Pydantic v2 extractor app (`app/{main,schemas,security,providers}.py`), pytest security/schema suite (`6/6`), `ci.yml` `ai-service` job.
- **Frontend (`apps/web`):** `/recordings` workspace + visually separated `AI Call Insights` viewer with human-approved Follow-up trigger & inaccuracy flagging, [RecordingsPage.test.tsx](apps/web/src/app/recordings/__tests__/RecordingsPage.test.tsx) (`4` tests), `/settings` consent policy, `/calls` deep link, `AppShell` & `dashboard`, `api-client.ts` & tests (`44/44`).
- **Contracts & Docs:** `openapi.yaml` (`0.7.0-phase7`, `76` paths, `37` schemas), `PHASE_STATUS.md`, `phase-0-decisions.md`, `privacy-consent-retention-assumptions.md`, `system-architecture-and-adrs.md` (`ADR-011`, `ADR-012`), `.env.example`, `render.yaml`, `ci.yml`, `README.md`, `progress.md`

### Prior Pushed History (`origin/main` through `3ecb292`)
- `3ecb292` — `chore(infra,docs): update storage/worker config, render blueprint, and progress tracker`
- `2c3fc9c` — `fix(api): add R2/S3 StoragePort adapter, SKIP LOCKED worker claiming, and rate limiter eviction`
- `bf26ae7` — `chore(contracts,docs): update OpenAPI 0.5.0-phase5, PHASE_STATUS, and progress tracker`
- `52eb9a4` — `feat(web): implement Phase 5 Reports workspace, unit tests, and export drawer`
- `e64046a` — `feat(api): add Phase 5 reports, excluded numbers, and sync/async CSV/XLSX exports`
- `f5caa5a` — `docs(phase5): record Phase 5 decisions, metric formulas, and ADR-010`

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
| **`TBD-016`** | First prebuilt CRM connector | Phase 8 | Deferred |
| **`TBD-014`, `TBD-015`** | Payment gateway, GST/tax rules, plan quotas/pricing | Phase 9 | Deferred |
| **`TBD-017`–`TBD-019`** | Data retention periods, load profile, availability/RTO/RPO | Phase 10 | Deferred |

---

## 5. Technical Debt & Known Risks Register

| Status / Severity | Component / Area | Observation & Evidence | Impact / Action |
| :--- | :--- | :--- | :--- |
| **Resolved** | Private Object Storage ([S3CompatibleStorageAdapter.java](services/api/src/main/java/com/callos/platform/storage/S3CompatibleStorageAdapter.java)) | Implemented zero-dependency JDK SigV4 Cloudflare R2 / S3 adapter behind `StoragePort`, switchable via `app.storage.provider=r2|s3|local` with shared path-traversal validation (`StorageProperties`, `render.yaml`). | Ready for Phase 6 audio recordings and multi-instance staging; unit-tested (`8` new tests). |
| **Resolved** | Worker Job Claiming & Isolation ([ExportWorkerProcessor.java](services/api/src/main/java/com/callos/platform/exports/ExportWorkerProcessor.java)) | Implemented `FOR UPDATE SKIP LOCKED` atomic `claimQueuedJobIds` + per-job transaction execution and isolated `@Scheduled` polling to `--app.mode=worker` (or explicit `app.exports.scheduler-enabled=true`). | Prevents duplicate pickup across concurrent worker/API replicas; verified via unit + integration tests. |
| **Resolved (Node-Local)** | Rate Limiter Memory Growth ([InMemoryRateLimiter.java](services/api/src/main/java/com/callos/platform/security/InMemoryRateLimiter.java)) | Added atomic per-bucket window tracking and periodic stale bucket eviction respecting each bucket's TTL. | Heap leak fixed; distributed Redis `RateLimiterPort` remains planned for Phase 10–11 multi-node scale (`TBD-010`). |
| **Resolved** | Doc Hygiene ([README.md](README.md)) | Removed duplicate `### 5. Android Companion` section. | Clean documentation. |
| **Medium** | Report Aggregation Scaling ([ReportsService.java](services/api/src/main/java/com/callos/platform/reports/ReportsService.java)) | Evaluates org call events in JVM memory for guaranteed parity across UI & exports. | Move heavy aggregates to SQL / materialized views before Phase 10–11 enterprise volume (`TBD-018`). |
| **Medium** | Live PostgreSQL Integration Verification ([application-test.yml](services/api/src/main/resources/application-test.yml), [ci.yml](.github/workflows/ci.yml)) | Maven `verify` validates `V1`–`V7` + `SKIP LOCKED` on H2 `MODE=PostgreSQL`; local machine has PostgreSQL 17 (`psql.exe`) installed without Docker. | Smoke-test `local` profile against local PostgreSQL 17 or Render Staging PostgreSQL before cloud cutover. |
| **Medium** | Android Local SDK Verification (`apps/android`) | `ANDROID_HOME` absent locally; Android build/tests wired via GitHub Actions `android` job (`ci.yml`). | Verify CI run on GitHub Actions and physical devices (`TBD-002`). |
| **Resolved** | AI Orchestration Service (`services/ai-service`) | Implemented FastAPI + Pydantic v2 internal extractor (`/internal/v1/insights/extract`) with XML fencing, OpenAI strict JSON schema adapter, leakage filters, and `6/6` pytest tests (`ci.yml`). | Live OpenAI smoke check awaits `.env` `OPENAI_API_KEY` at deployment/staging. |

---

## 6. Verification Baseline Snapshot (Latest Observed)

- **Backend (`e:\callos\services\api`):**
  - Command: `mvn.cmd -f "e:\callos\services\api\pom.xml" -o clean verify`
  - Result: **`Tests run: 108, Failures: 0, Errors: 0, Skipped: 0`**, `168` main & `48` test Java files, Flyway validated `7` migrations (`V1`–`V7`), `BUILD SUCCESS`, Spring Boot JAR repackaged.
- **AI Microservice (`e:\callos\services\ai-service`):**
  - Command: `python -m pytest -v`
  - Result: **`6 passed`**, `0` warnings/failures (internal token auth, sales extraction, delimiter-escape/injection blocking, strict schema validation `422`, OpenAI JSON schema mock transport, transcript-redacted logging).
- **Frontend (`e:\callos\apps\web`):**
  - Commands: `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build`
  - Result: ESLint `0` warnings/errors, `tsc --noEmit` exit `0`, Vitest **`13` files / `44` tests passing**, Next.js production build **`22/22` static routes** built cleanly.
- **API Contract (`e:\callos\packages\api-contracts\openapi.yaml`):**
  - Python `yaml.safe_load` check passed: version `0.7.0-phase7`, `76` paths, `37` component schemas.

---

## 7. Quick Resume Checklist

1. **Optional GitHub Sync & Live DB Verification:** Commit and push Phases 6 & 7 to `OnkarGulhane/Shraviq` (`main`), and optionally run local PostgreSQL 17 (`pg_isready` port `5432`) / Render staging smoke verification.
2. **Product Owner Approval for Phase 8:** Explicitly approve starting **Phase 8 (CRM Connectors, Signed Outbound Webhooks & Automation — `R-02`, `TBD-016`)**.
