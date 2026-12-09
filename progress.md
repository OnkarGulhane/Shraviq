# Shraviq (CallOS) — Project Progress, Technical Debt & Resume Tracker

**Last Updated:** 2026-12-09 (15:25 IST)  
**Repository:** `OnkarGulhane/Shraviq` ([github.com/OnkarGulhane/Shraviq](https://github.com/OnkarGulhane/Shraviq))  
**Working Branch:** `main` (`origin/main` synced through Phase 5)  
**Current Milestone:** **Phase 5 Completed** | **Next Gate:** **Phase 6 (Awaiting Product Owner Approval)**

---

## 1. Executive Summary

| Dimension | Current State |
| :--- | :--- |
| **Product / Scope** | AI-Powered Call Management & Conversation Intelligence Platform for Sales & Inside-Sales SMB Teams |
| **Completed Phases** | **Phases 0, 1, 2, 3, 4, and 5** (Foundation, Multi-Org RBAC Auth, Android Companion & Call Sync, CRM Contacts/Follow-ups/Deals, Reports/Exclusions & Async CSV/XLSX Exports) |
| **Paused / Next Phase** | **Phase 6** — Recording Storage, Consent, Playback & Transcription Foundation (**Requires PO Sign-Off + `TBD-004` / `TBD-006`**) |
| **Backend Verification (`services/api`)** | **PASS** — `mvn.cmd -o clean verify` (`78/78` tests passing, `0` failures/errors/skipped, `130` main Java files, `35` test Java files, `5` Flyway migrations validated, JAR built) |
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

### Phase 5 Changeset (Committed on `main`)
- **Migration:** [V5__reports_excluded_numbers_and_exports.sql](services/api/src/main/resources/db/migration/V5__reports_excluded_numbers_and_exports.sql)
- **Backend (`services/api`):** `StoragePort`, `LocalPrivateStorageAdapter`, `ExcludedPhoneNumber*`, `ReportsService`, `ReportsController`, `TabularExportWriter`, `Export*`, `ExportsController`, updated `OpportunityService` & `CallLogService`, `application-test.yml`, plus 6 new Phase 5 unit/integration test classes
- **Frontend (`apps/web`):** `/reports` page & tests, updated `api-client.ts` & tests, `AppShell.tsx` & tests, `dashboard/page.tsx`
- **Contracts & Governance Docs:** `openapi.yaml` (`0.5.0-phase5`), `PHASE_STATUS.md`, `README.md`, `phase-0-decisions.md`, `domain-glossary-and-metrics.md`, `system-architecture-and-adrs.md`, `progress.md`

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

| Severity | Component / Area | Observation & Evidence | Impact / Risk | Target Phase / Action |
| :--- | :--- | :--- | :--- | :--- |
| **High** | Private Object Storage ([LocalPrivateStorageAdapter.java](services/api/src/main/java/com/callos/platform/storage/LocalPrivateStorageAdapter.java)) | Writes export artifacts to local filesystem (`java.io.tmpdir/callos-private-storage` unless `app.storage.local-dir` is set). | Ephemeral container restarts or multi-replica deployments lose artifacts across instances. | **Phase 6 / Staging**: Implement Cloudflare R2 (`TBD-011`, `ADR-005`) S3-compatible `StoragePort` adapter before hosting recordings or scaling workers. |
| **High** | Worker Job Scheduling & Claiming ([ExportWorkerProcessor.java](services/api/src/main/java/com/callos/platform/exports/ExportWorkerProcessor.java), [WorkerModeRunner.java](services/api/src/main/java/com/callos/platform/worker/WorkerModeRunner.java)) | Export poller (`@Scheduled(fixedDelay = 3000)`) runs whenever `app.exports.scheduler-enabled` defaults `true` without `FOR UPDATE SKIP LOCKED` row-level locking or strict `--app.mode=worker` gating. | Concurrent API/worker instances could double-pick the same `QUEUED` export row under load. | **Phase 6**: Gate schedulers on worker mode / worker flag and claim jobs atomically using PostgreSQL `SKIP LOCKED` (`ADR-004`). |
| **Medium** | Distributed Rate Limiting ([InMemoryRateLimiter.java](services/api/src/main/java/com/callos/platform/security/InMemoryRateLimiter.java)) | Uses node-local `ConcurrentHashMap<String, Deque<Instant>>` without distributed state or periodic stale-bucket eviction. | Rate limits are per-instance under multi-node scaling and map keys accumulate over long uptimes. | **Phase 10–11**: Add periodic key eviction or migrate `RateLimiterPort` to Redis (`TBD-010`). |
| **Medium** | Report Aggregation Scaling ([ReportsService.java](services/api/src/main/java/com/callos/platform/reports/ReportsService.java)) | Loads org call events in date range and evaluates P0/P1 metrics in JVM memory for guaranteed parity across UI & exports. | High memory/latency under large multi-year or enterprise tenant datasets. | **Phase 10–11**: Push heavy aggregates to SQL queries / materialized views once load profile (`TBD-018`) requires it. |
| **Medium** | Live PostgreSQL Integration Verification ([application-test.yml](services/api/src/main/resources/application-test.yml), [ci.yml](.github/workflows/ci.yml)) | Maven `verify` validates all `5` Flyway migrations on H2 (`MODE=PostgreSQL`), while real PostgreSQL 16 verification relies on `docker compose up -d postgres` / staging Render PostgreSQL. | Subtle PostgreSQL-only query/index edge cases are untested in offline CI H2 runs. | **Pre-Staging / Phase 6**: Add Testcontainers or Docker PostgreSQL CI verification step and smoke-test live `local` profile. |
| **Medium** | Android Local SDK Verification (`apps/android`) | `ANDROID_HOME` is absent on the current Windows dev workstation; Android tests run via GitHub Actions `android` job only (`ci.yml`). | Local edits to Kotlin companion require CI feedback or Android SDK install, plus OEM hardware tests (`TBD-002`). | **Phase 6 / Pre-Release**: Run GitHub Actions `android` job and test physical target devices (Android 10–15). |
| **Low** | AI Orchestration Stub (`services/ai-service`) | Contains only skeleton [README.md](services/ai-service/README.md). | No runnable AI worker service yet. | **Phase 6–7**: Implement transcription/extraction FastAPI pipeline after `TBD-004` & `TBD-006`. |
| **Low** | Minor Doc Duplication ([README.md](README.md)) | Lines `29–34` and `46–51` duplicate the `### 5. Android Companion` snippet. | Cosmetic only. | **Next Docs Edit**: Remove duplicate block in `README.md`. |

---

## 6. Verification Baseline Snapshot (Latest Observed)

- **Backend (`e:\callos\services\api`):**
  - Command: `mvn.cmd -f "e:\callos\services\api\pom.xml" -o clean verify`
  - Result: **`Tests run: 78, Failures: 0, Errors: 0, Skipped: 0`**, Flyway validated `5` migrations (`V1`–`V5`), `BUILD SUCCESS`, Spring Boot JAR repackaged.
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
