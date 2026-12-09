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
| **Phase 5** | Reports, Excluded Phone Numbers & Asynchronous Export Jobs (`RPT-001`–`RPT-012`, `EXC-001`–`EXC-005`, `EXP-001`–`EXP-007`) | **Pending PO Approval** | Waiting for Product Owner permission & `TBD-007` / `TBD-020` confirmation |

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

## Next Pending Step (Requires Explicit PO Approval)
1. **Product Owner Sign-Off** to start **Phase 5 (Reports, Excluded Phone Numbers & Asynchronous Exports)**.
2. **Confirm Open Decisions (`TBD-007`, `TBD-020`):**
   - `TBD-007`: Sign off on the remaining reporting formulas in [domain-glossary-and-metrics.md](docs/product/domain-glossary-and-metrics.md) §4 (connected calls, never attended, not picked up by client, avg connected duration, unique clients).
   - `TBD-020`: Export formats (`CSV` vs `CSV + XLSX`) and sync/async row threshold cap.
