# Phase 0 Decisions & TBD Register Log

**Updated:** 2026-12-08  
**Sources:** SRS §15 (`TBD-001`–`TBD-022`), PRD §19, and Product Owner Phase 0 Decisions

---

## 1. Approved Phase 0 & Phase 1 Decisions

| ID / Topic | Decision Approved by Product Owner | Impacted Phases / Modules |
|---|---|---|
| **PRD Q1 — Target Customer Segment** | **Sales and inside-sales SMB teams** | Optimizes Phase 0/4/5 workflows for lead progression, follow-ups, call conversion, and deal closing. |
| **TBD-002 / TBD-003 — MVP Audio & Android Strategy** | **Call metadata first + user-uploaded recordings** (add Android device capture only where physical device-matrix tests pass) | Guarantees Phases 3–5 deliver full metadata + CRM value without blocking on OEM/Play Store recording restrictions; Phase 6 supports user/authorized uploads first. |
| **TBD-005 — Initial Transcription Languages** | **English** | Simplifies initial STT benchmarking and evaluation dataset for Phase 6/7 (Hindi/Marathi/code-switched speech deferred to P1/P2). |
| **TBD-008 / TBD-021 — Excluded Phone Numbers Scope** | **Reports and Analytics only** (excluded numbers remain visible in Call Logs, CRM, and AI unless hidden by RBAC) | Locks `EXC-003` / `EXC-005` behavior for Phase 5 reporting queries. |
| **TBD-009 — Role-Permission Matrix** | **Employees** manage own/assigned calls, contacts, follow-ups, own reports, and own recordings; **Managers** access team scope (calls, reports, deals, team recordings) | Unblocks Phase 2 RBAC matrix implementation (`screen-inventory-and-flows.md` §3). |
| **TBD-010 — Queue & Rate-Limit Strategy** | **PostgreSQL transactional outbox/job queue initially; add Redis when scaling/rate-limiting needs it** | Keeps Phase 1 infra lean while preserving ACID outbox durability (`ADR-004`). |
| **TBD-011 — Object Storage Provider** | **Cloudflare R2** (S3-compatible, private bucket, zero egress) | Isolated behind `StoragePort` (`ADR-005`). |
| **TBD-012 — Managed PostgreSQL Provider** | **Render Managed PostgreSQL** | Standard PostgreSQL 16+, Flyway migrations, automated backups (`ADR-006`). |
| **TBD-022 — Working Hours Calculation** | **Schedule-based:** calls occurring inside configured organization working start/end hours minus break duration (org timezone) | Feeds `RPT-006`, `RPT-012`, and `SET-008` cleanly without inferring work hours from call duration. |
| **ADR-002 — Web Auth Transport** | **Short-lived Access Bearer Token in memory + `HttpOnly` Refresh Cookie** (Android uses revocable `DeviceCredential`) | Balances XSS resistance with clean Vercel-to-Render cross-origin API calls (`ADR-002`). |
| **R-01 — MVP Release & Billing Boundary** | **Ship MVP-1 after Phase 5/7 with seeded/manual plan entitlements (`P0`); live payment gateway & GST invoices in Phase 9 (`P1`)** | Accelerates first production launch while honoring SRS billing controls once enabled. |
| **R-02 — Webhook Event Naming** | Standardize on SRS event names (`opportunity.status_changed`, `followup.created`, `call.created`, `call.updated`, `lead.status_changed`, `transcript.completed`) | Canonical contract for Phase 8 webhooks and OpenAPI docs. |
| **R-03 — Contact Merge Priority** | **Included in Phase 4** (PO approved both `CRM-005` duplicate detection and `CRM-006` audited merge in Phase 4) | Ships complete deduplication & safe merge with secondary phone/note/call/deal provenance intact. |
| **R-04 — `NotificationPreference` Priority** | **P1** (SRS `SET-006`) — retain entity in logical ERD for future notification preferences | Aligns PRD §10 data model with SRS §3.14 priority. |
| **R-05 — Phone Masking Setting** | **P0** (`CALL-016`) — add `phone_masking_enabled` (and mask rule) to Organization Settings (`SET-*`) | Ensures Call Logs masking has an explicit organization configuration source. |
| **TBD-013 — Email Provider & Rules** | **Resend API adapter behind `EmailPort`** (plus safe console/mock adapter for local/test) | Used in Phase 2 for invitation and password-reset emails (`AUTH-003`, `ORG-005`). |
| **Phase 2 Onboarding Policy (`AUTH-001`)** | **Allow immediate sign-in & org creation on registration** (with `email_verified` flag for optional verification); require single-use token verification on invitations & password resets | Smooth onboarding without blocking initial organization setup. |
| **TBD-002 — Target Android Devices & Min OS** | **Android 10+ (API 29) through Android 15 (targetSdk 35)** across Samsung, Xiaomi, OnePlus, Stock devices | Sets Android `minSdk=29` / `targetSdk=35` and physical device matrix scope (`ADR-007`). |
| **ADR-007 — Android Distribution Channel** | **Private Enterprise APK / Managed Google Play** | Supports permitted `READ_CALL_LOG` metadata collection with explicit org consent and clear in-app notices. |
| **CALL-016 — Phone Number Masking Behavior** | Mask middle digits (`******3210`) for **Employees and Managers** when `phone_masking_enabled = true`; **Owners and Admins** see full numbers (full numbers retained server-side for search/matching) | Enforced in Call Logs API responses and CSV exports. |
| **CRM-007 — Org Lead Statuses** | Seed **`New`, `Contacted`, `Interested`, `Qualified`, `Not Interested`, `Converted`** by default and allow **Owner / Admin** customization | Stored per organization in `lead_statuses` table and selectable on contacts & call logs. |
| **DEAL-004 — Opportunity Close / Reopen Permissions** | **Employees** manage/close/reopen their own assigned deals; **Managers** manage team deals; **Owner / Admin** manage org-wide deals | Enforced alongside `OpportunityStatusHistory` audit trail (`DEAL-005`, `DEAL-010`, `DEAL-011`). |
| **TBD-007 — Report Metric Formulas** | Approved all candidate definitions in `domain-glossary-and-metrics.md` §4 (`Connected Calls` = INCOMING/OUTGOING `duration > 0`, `Never Attended` = missed/rejected/0s incoming with no subsequent connected call in window, `Not Picked Up` = OUTGOING `duration == 0`, `Unique Clients` = distinct contact/E.164 key, `Deal Conversion Rate` = `CLOSED_WON / (CLOSED_WON + CLOSED_LOST)`) | Locked for Phase 5 Summary, Breakdown Tabs, and unit fixture validation. |
| **TBD-020 — Export Formats & Async Threshold** | **CSV + XLSX**, synchronous download up to **1,000 rows**, queued async `ExportJob` above **1,000 rows** (max **100,000 rows**) | Implemented via private `StoragePort`, background worker, and expiring download token. |
| **RPT-007 — Analytical Tabs Scope** | Deliver P0 (`Summary`, `Employee Summary`, `Call History`) plus P1 tabs (`Day-wise`, `Hourly`, `Monthly`, `Never Attended`, `Not Picked Up`, `Unique Clients`) in Phase 5 | Shared filters applied consistently across cards, charts, tables, and exports. |
| **EXC-001 / EXC-003 — Excluded Numbers Access** | **Owner and Admin only (`SETTINGS_MANAGE`)**, applied retroactively to **Reports and report exports only** | Excluded numbers remain visible in Call Logs and Contacts per `TBD-008/021`. |
| **TBD-004 — Recording Notice & Consent Workflow** | **Org-level recording policy toggle + admin-editable disclosure text + mandatory per-upload/device consent attestation flag** stored on every `Recording` entity (`REC-001`, `DEV-015`) | Enforced before issuing recording upload sessions and visible in Settings & upload drawers. |
| **TBD-006 — STT & LLM Provider Stack** | **Deepgram (STT) + OpenAI (LLM)** behind vendor-neutral `TranscriptionPort` / AI adapter interfaces (with deterministic `mock` adapter for local/test) | Decouples backend orchestration (`ADR-008`) for Phase 6 STT transcription and Phase 7 AI summaries/insights. |
| **Phase 6 Scope (`REC-*`, `AI-001`–`008`)** | Full SRS Phase 6: private audio upload/validation, quota & consent gating, short-lived playback URLs, retention/legal hold, plus async `TranscriptionJob` lifecycle & transcript viewer | Defers AI call summaries/scorecards/evals (`AI-009`–`017`) cleanly to Phase 7. |

| **TBD-016 — First Prebuilt CRM Connector & Automation Templates (`INT-014`)** | **Zoho CRM (via Zoho Flow)** as first prebuilt CRM connector, alongside **Zapier / Pabbly Connect / Make** webhook automation templates and **Custom Signed HTTPS Webhooks (`P0`)** (`LeadSquared`, `Odoo`, `B2B Bricks` listed in catalog roadmap) | Locks Phase 8 connector implementation and Zoho Flow payload mapping alongside all 6 `R-02` webhook events. |
| **Phase 8 Event Coverage (`R-02`)** | All 6 canonical SRS business events enabled: `call.created`, `call.updated`, `lead.status_changed`, `followup.created`, `opportunity.status_changed`, `transcript.completed` | Emitted transactionally before worker dispatch via `PlatformBusinessEvent` -> durable `webhook_events`. |
| **TBD-014 — Payment Gateway, GST & Invoicing (`BILL-006`–`BILL-014`)** | **Razorpay** primary gateway behind `PaymentProviderPort` (+ deterministic `MockPaymentProviderAdapter`); **18% GST added on subtotal** (9% CGST + 9% SGST intra-state vs 18% IGST inter-state relative to supplier state `MH` / Maharashtra); sequential **`INV-YYYYMM-NNNNNN`** invoice numbering; idempotent HMAC-SHA256 webhook activation only | Ensures frontend redirects never unlock entitlements (`BILL-014`) and GST tax invoices include valid tenant-scoped PDF downloads. |
| **TBD-015 — Plans, Quotas, Add-ons & Grace Period (`BILL-001`–`BILL-005`, `BILL-015`)** | Evaluation `TRIAL` (10 seats, 5 GB, 300 mins) -> **`STARTER`** (`INR 499`/seat/mo, 5 GB, 300 mins/mo) & **`GROWTH`** (`INR 999`/seat/mo, 25 GB, 1,500 mins/mo); Add-on packs (`+10 GB` `INR 299`/mo, `+500 mins` `INR 499`/mo); **7-day grace period** on failed payments before downgrade/suspension | Enforces seats, storage, and monthly transcription quotas consistently in backend services. |
| **TBD-017 — Data Retention & Automated Purge Defaults (`DATA-009`, `NFR-PRIV-004`)** | **Standard B2B SaaS defaults:** Call metadata `36 months` (`1095` days), Audio Recordings / Transcripts / AI Insights `180 days` (blocked under `LEGAL_HOLD`), Async Exports `7 days` (`EXPIRED` + storage purge), Webhook delivery logs `90 days`, Audit logs `365 days`, **Invoices & Payment Records `8 years` statutory GST hold** | Enforced via `organizations` retention columns, `RetentionSweepService`, and `retention_purge_runs` (`V10`). |
| **TBD-018 — Launch Load Profile & Scaling Baseline (`NFR-PERF-001`–`003`, `NFR-SCL`)** | **SMB MVP Launch Profile:** `100` active orgs (`~1,500` users, `50,000` calls/day, `~100 RPS` sustained / `250 RPS` peak), API reads P95 `<= 500 ms`, Reports P95 `<= 2,000 ms`, HikariCP pooling + HTTP gzip compression + optional multi-node JDBC distributed rate limiting (`RateLimiterPort`) | Drives `V10` composite indexes, query-plan benchmarks, and Render container sizing. |
| **TBD-019 — Production Availability, RPO & RTO (`NFR-REL-005`, `NFR-REL-006`)** | **99.5% Availability Target | RPO <= 24h | RTO <= 4 hours:** Daily automated managed PostgreSQL backups (plus PITR where tier supports), Cloudflare R2 versioning + lifecycle protection, monthly restore drills | Anchors disaster recovery, backup restore, rollback, and alerting runbooks (`docs/operations/`). |

---

## 2. Remaining Pre-Phase-1 / Phase-Specific Inputs Needed

| ID | Topic | Required By | Current Status |
|---|---|---|---|
| **TBD-001** | Final product name, domain (`app.<domain>`, `api.<domain>`), and brand assets | **Phase 1 / Launch** | Using `Shraviq` repository slug (`callos` technical code slug) |

---

## 3. Approved Phase 10 Baselines (`TBD-017`–`TBD-019`)

- `TBD-017`: Approved default retention windows (`Calls` `1095` days / `36` months, `Recordings`/`Transcripts`/`AI Insights` `180` days unless `LEGAL_HOLD`, `Async Exports` `7` days, `Webhook Deliveries` `90` days, `Audit Logs` `365` days, `GST Invoices & Payments` immutable `8`-year statutory retention); external legal counsel sign-off remains gated before formal compliance claims (`NFR-PRIV-007`).
- `TBD-018`: Approved SMB launch load profile (`100` active orgs, `~1,500` users, `50,000` calls/day, `~100 RPS` sustained / `250 RPS` peak, API P95 `<= 500 ms`, Reports P95 `<= 2,000 ms`).
- `TBD-019`: Approved production SLA/DR baseline (`99.5%` availability target, `RPO <= 24h`, `RTO <= 4h`).
