# Shraviq (CallOS) — Project Progress, Technical Debt & Resume Tracker

**Last Updated:** 2026-12-10 (17:12 IST)  
**Repository:** `OnkarGulhane/Shraviq` ([github.com/OnkarGulhane/Shraviq](https://github.com/OnkarGulhane/Shraviq))  
**Working Branch:** `main` (`origin/main` synced through Phase 5 + Pre-Phase-6 hardening)  
**Current Milestone:** **Phase 5 + High-Priority Technical Debt Completed** | **Next Gate:** **Phase 6 (Awaiting Product Owner Approval)**

---

## 1. Executive Summary

| Dimension | Current State |
| :--- | :--- |
| **Product / Scope** | AI-Powered Call Management & Conversation Intelligence Platform for Sales & Inside-Sales SMB Teams |
| **Completed Phases** | **Phases 0–5 + Pre-Phase-6 Hardening** (Foundation, Multi-Org RBAC Auth, Android Companion & Call Sync, CRM/Deals, Reports/Exports + Cloudflare R2/S3 `StoragePort`, `SKIP LOCKED` Worker Claiming, Rate-Limiter Eviction) |
| **Paused / Next Phase** | **Phase 6** — Recording Storage, Consent, Playback & Transcription Foundation (**Requires PO Sign-Off + `TBD-004` / `TBD-006`**) |
| **Backend Verification (`services/api`)** | **PASS** — `mvn.cmd -o clean verify` (`90/90` tests passing, `0` failures/errors/skipped, `132` main Java files, `39` test Java files, `5` Flyway migrations validated, JAR built) |
| **Frontend Verification (`apps/web`)** | **PASS** — `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` (`12` test files / `38` tests passing), `npm.cmd run build` (`21/21` static routes) |
| **OpenAPI Contract (`packages/api-contracts`)** | **`0.5.0-phase5`** — `56` paths, `26` schemas (YAML syntax verified) |
| **Android Companion (`apps/android`)** | Implemented (`24` files); JVM unit tests wired in [ci.yml](.github/workflows/ci.yml) (`android` job); not run locally because `ANDROID_HOME` is absent on dev machine |
| **AI Service (`services/ai-service`)** | Documentation stub only ([README.md](services/ai-service/README.md)); implementation starts in Phase 6/7 |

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
| **Phase 6** | Call Recording Storage, Consent, Playback & Transcription Foundation | **Pending PO Approval** | Requires PO approval + `TBD-004` (recording consent copy/workflow) & `TBD-006` (STT/LLM provider) |
| **Phase 7** | AI Call Summaries, Extracted Actions, Prompt-Injection Isolation & Quality Evals | **Planned** | FastAPI `services/ai-service` integration (`ADR-008`), structured extraction, quality evals |
| **Phase 8** | Outbound Signed Webhooks, Delivery Retries & CRM Connectors | **Planned** | Canonical webhook events (`R-02`), HMAC signatures, `TBD-016` prebuilt CRM connector |
| **Phase 9** | Subscriptions, Billing, Plans & GST Invoicing | **Planned** | Requires `TBD-014` (payment gateway/tax) and `TBD-015` (commercial plans/quotas) |
| **Phase 10–11** | Production Hardening, Load Testing, SLA/DR & Provider Scaling | **Planned** | Requires `TBD-017`–`TBD-019` (retention, load profile, availability/RTO/RPO) |

---

## 3. Git History & Current Repository Footprint

### Pushed History (`origin/main` -> `https://github.com/OnkarGulhane/Shraviq.git`)
- `a66ecc0` — `docs(phase0): add repository baseline, architecture ADRs, PRD/SRS specs, and governance`
- `438218c` — `chore(infra,ci): add PostgreSQL/Docker setup, Render deployment guide, and GitHub Actions CI`
- `77d04a8` — `feat(api): implement Phase 1-4 Spring Boot platform, Flyway V1-V4 migrations, and 70 automated tests`
- `786f8b3` — `feat(web): implement Phase 1-4 Next.js UI for auth, orgs, devices, call logs, CRM, and deals`
- `3499e3e` — `feat(android,contracts): add Kotlin Android companion app and OpenAPI 0.4.0-phase4 contract`

### Pre-Phase-6 Technical Debt Remediation Changeset (Committed on `main`)
- **Cloudflare R2 / S3-Compatible `StoragePort`:** [StorageProperties.java](services/api/src/main/java/com/callos/platform/config/StorageProperties.java), [StoragePort.java](services/api/src/main/java/com/callos/platform/storage/StoragePort.java) (shared path-traversal validation), [LocalPrivateStorageAdapter.java](services/api/src/main/java/com/callos/platform/storage/LocalPrivateStorageAdapter.java) (`provider=local`), [S3CompatibleStorageAdapter.java](services/api/src/main/java/com/callos/platform/storage/S3CompatibleStorageAdapter.java) (zero-dependency JDK SigV4 `provider=r2|s3`)
- **Atomic Worker Claiming & Scheduler Isolation:** [ExportJobRepository.java](services/api/src/main/java/com/callos/platform/exports/ExportJobRepository.java) (`FOR UPDATE SKIP LOCKED`), [ExportService.java](services/api/src/main/java/com/callos/platform/exports/ExportService.java), [ExportWorkerProcessor.java](services/api/src/main/java/com/callos/platform/exports/ExportWorkerProcessor.java) (worker-mode / explicit-flag isolation), [WorkerModeRunner.java](services/api/src/main/java/com/callos/platform/worker/WorkerModeRunner.java)
- **Rate Limiter & Config Hygiene:** [InMemoryRateLimiter.java](services/api/src/main/java/com/callos/platform/security/InMemoryRateLimiter.java) (atomic per-bucket stale window eviction), `application.yml`, `application-local.yml`, `application-test.yml`, `.env.example`, `infra/deployment/render.yaml`, `infra/deployment/README.md`, `README.md`
- **New/Updated Tests:** `StoragePropertiesTest` (1), `StorageAdapterSelectionTest` (3), `S3CompatibleStorageAdapterTest` (4), `ExportWorkerProcessorTest` (2), `ExportServiceTest` (3), `InMemoryRateLimiterTest` (2), `Phase5ReportsAndExportsIntegrationTest` (`SKIP LOCKED` idempotency)

---

## 4. Resolved Decisions vs. Open Decisions (`TBD` Register)

### Key Locked Decisions (Phases 0–5)
- **Target Segment & Launch Scope:** Sales & inside-sales SMB teams (`PRD Q1`); MVP launch metadata-first + user-uploaded recordings before OEM device capture (`TBD-002`, `TBD-003`); English transcription first (`TBD-005`).
- **Infra & Security Architecture:** Modular monolith (`ADR-001`), memory access JWT + `HttpOnly` refresh cookie (`ADR-002`), PostgreSQL transactional outbox first (`TBD-010`, `ADR-004`), Cloudflare R2 target via `StoragePort` (`TBD-011`, `ADR-005`), Render Managed PostgreSQL (`TBD-012`), Resend behind `EmailPort` (`TBD-013`).
- **Domain Rules:** Phone masking (`******3210`) for Employees/Managers when enabled (`CALL-016`), seeded customizable Lead Statuses (`CRM-007`), Phase 4 P0+P1 duplicate detection & audited merge (`R-03`), scope-based deal close/reopen (`DEAL-004`).
- **Phase 5 Rules:** Approved metric formulas (`TBD-007`), schedule-based working hours in org timezone (`TBD-022`), CSV + XLSX sync (`<= 1,000`) / async (`> 1,000`–`100,000`) exports (`TBD-020`), Owner/Admin-only exclusions scoped to Reports & report exports (`EXC-001`, `EXC-003`, `TBD-008`, `TBD-021`).

### Open Inputs Needed Before Subsequent Phases

| ID | Topic | Blocking Phase | Current Status |
| :--- | :--- | :--- | :--- |
| **`TBD-004`** | Exact call recording consent copy & disclosure workflow | **Phase 6** | Pending PO + Legal review |
| **`TBD-006`** | Exact STT & LLM vendor selection | **Phase 6 / 7** | Pending PO confirmation |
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
| **Medium** | Live PostgreSQL Integration Verification ([application-test.yml](services/api/src/main/resources/application-test.yml), [ci.yml](.github/workflows/ci.yml)) | Maven `verify` validates `V1`–`V5` + `SKIP LOCKED` on H2 `MODE=PostgreSQL`; local machine has PostgreSQL 17 (`psql.exe`) installed without Docker. | Smoke-test `local` profile against local PostgreSQL 17 or Render Staging PostgreSQL before Phase 6 cutover. |
| **Medium** | Android Local SDK Verification (`apps/android`) | `ANDROID_HOME` absent locally; Android build/tests wired via GitHub Actions `android` job (`ci.yml`). | Verify CI run on GitHub Actions and physical devices (`TBD-002`) during Phase 6. |
| **Low** | AI Orchestration Stub (`services/ai-service`) | Skeleton [README.md](services/ai-service/README.md) only. | Implement FastAPI pipeline in Phase 6–7 after `TBD-004` & `TBD-006`. |

---

## 6. Verification Baseline Snapshot (Latest Observed)

- **Backend (`e:\callos\services\api`):**
  - Command: `mvn.cmd -f "e:\callos\services\api\pom.xml" -o clean verify`
  - Result: **`Tests run: 90, Failures: 0, Errors: 0, Skipped: 0`**, `132` main & `39` test Java files, Flyway validated `5` migrations (`V1`–`V5`), `BUILD SUCCESS`, Spring Boot JAR repackaged.
- **Frontend (`e:\callos\apps\web`):**
  - Commands: `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build`
  - Result: ESLint `0` warnings/errors, `tsc --noEmit` exit `0`, Vitest **`12` files / `38` tests passing**, Next.js production build **`21/21` static routes** built cleanly.
- **API Contract (`e:\callos\packages\api-contracts\openapi.yaml`):**
  - Python `yaml.safe_load` check passed: version `0.5.0-phase5`, `56` paths, `26` component schemas.

---

## 7. Quick Resume Checklist (After Break)

1. **Product Owner Approvals for Phase 6:**
   - Explicitly approve starting **Phase 6 (Recording Storage, Consent, Playback & Transcription Foundation)**.
   - Confirm **`TBD-004`** (recording consent text/attestation workflow) and **`TBD-006`** (STT/LLM provider stack).
2. **Optional Pre-Phase-6 Infra Checks:**
   - Verify GitHub Actions CI run (`backend`, `frontend`, `android`, `docker-build`) on remote runner.
   - Start local PostgreSQL (`docker compose -f infra/compose/docker-compose.yml up -d postgres`) to test live DB migration execution beyond H2.
