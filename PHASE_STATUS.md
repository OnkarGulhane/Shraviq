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
| **Phase 8** | Outbound Signed Webhooks, Delivery Retries & CRM Connectors (`R-02`, `TBD-016`) | **Pending PO Approval** | Waiting for Product Owner permission & `TBD-016` CRM connector selection |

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
- **Backend (`services/api`) — `78/78` tests passing:**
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

## Next Pending Step (Requires Explicit PO Approval)
1. **Optional GitHub Sync & Live DB Check:** Commit & push Phases 6–7 to `OnkarGulhane/Shraviq` (`main`) and optionally run live PostgreSQL 17 / local `uvicorn` smoke check.
2. **Product Owner Sign-Off** to start **Phase 8 (CRM Connectors, Signed Outbound Webhooks & Automation — `R-02`, `TBD-016`)**.
