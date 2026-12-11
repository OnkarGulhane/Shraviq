# Screen Inventory, Role-Permission Matrix & Core User Flows

**Phase:** Phase 0 Baseline  
**Sources:** PRD v2.0 (§3, §5, §12, §13, Appendix A) & SRS v1.0 (§1.4, §3, §4.1, §9, Appendix A)  
**Status:** Implemented baseline across Phases 2–10 (core workspace routes delivered)

---

## 1. Global UI & Navigation Rules (`UI-001`–`UI-010`)

- **Permission-aware navigation:** Only render sections permitted by the user's backend capabilities; UI hiding never replaces backend authorization (`RBAC-001`).
- **Mandatory screen states (`UI-002`):** Every screen must implement distinct `Loading`, `Empty` (e.g., "no calls in date range" vs. "no synced devices"), `Error` (safe message + correlation ID), `Success`, and `Permission-Denied` states.
- **Data tables (`UI-003`):** Server-side pagination, sorting, and filtering; never load full tenant datasets into the browser (`NFR-PERF-002`).
- **Timestamps (`UI-007`):** APIs exchange UTC ISO-8601 timestamps; web UI formats them in the active organization's configured IANA timezone.
- **Accessibility & UX (`UI-004`–`UI-006`, `UI-010`):** Destructive actions require explicit confirmation naming the target resource; status badges never rely on color alone; charts have accessible labels and tabular equivalents; responsive across desktop, tablet, and core mobile web workflows.

---

## 2. Screen-by-Screen Inventory

### 2.1 Dashboard (`/dashboard`)
- **Purpose:** Organization landing view with high-level call activity, follow-up reminders, and onboarding/device sync status.
- **Authorized Roles:** Owner, Admin, Manager, Employee (scoped to permitted data; Billing User redirected to Billing).
- **Phase:** Incremental across Phases 2–5.

### 2.2 Call Logs (`/calls`) — Phase 3/4 (`CALL-001..017`, `CRM-*`, `EXP-*`)
- **Visible Columns (Screenshot-derived):** `Action`, `Date`, `Call Type`, `Phone Number` (supports optional org masking `CALL-016`), `Contact`, `Employee`, `Duration`, `Source` (SIM/source), `Device`, `Recording`, `Lead Status`, `Follow-up`, `Notes`, `Deal Status`.
- **Call Types:** `INCOMING`, `OUTGOING`, `MISSED`, `REJECTED`, `BLOCKED`, `UNKNOWN` (legacy/unsupported only).
- **Filters & Search:** Search by phone number and contact name; filter by date range, employee, call type, lead status, deal status, device, and recording availability.
- **Table Controls:** Server-side sorting (default: newest first), pagination, toggle column visibility, reset layout, clear filters, async filtered export (`EXP-001..007`).
- **Row / Detail Actions:** View Call Detail (metadata, contact timeline, permitted recording playback via short-lived URL, transcript, audit amendments), associate/correct contact (`CALL-008`), update lead status (`CALL-009`), update deal status (`CALL-009`), add/edit notes (`CALL-010`), create/update follow-up (`CALL-011`).
- **Immutability Rule (`CALL-017`):** Device-originated facts (timestamp, duration, raw number, call type) are never silently overwritten; corrections become audited amendments.

### 2.3 Contacts (`/contacts`) & Follow-ups (`/follow-ups`) — Phase 4 (`CRM-001..012`)
- **Contacts Fields:** Name, one or more phone numbers (original + E.164 normalized), email, company, tags, source, lead status (configurable; defaults: `New`, `Contacted`, `Interested`, `Qualified`, `Not Interested`, `Converted`), optional custom fields.
- **Capabilities:** Auto-match calls via normalized phone, duplicate detection (`CRM-005` P0), audited contact merge (`CRM-006` — **confirmed P1** per PO reconciliation `R-03`), unified Contact Timeline (calls, notes, status changes, follow-ups).
- **Follow-ups:** Owner, due date/time (UTC stored, org timezone displayed), status, linked contact/call.

### 2.4 Opportunities Closed (`/opportunities`) — Phase 4 (`DEAL-001..011`)
- **Filters:** Employee, date range (date basis must be explicit in UI), deal status (`OPEN`, `CLOSED_WON`, `CLOSED_LOST`, `REOPENED`).
- **Summary Cards & Visuals:** Key metrics (`Total Clients`, `Open Deals`, `Closed Deals`, `Reopened Deals`, `Conversion Rate`), deal-status distribution chart (+ tabular alternative).
- **Table Columns (Screenshot-derived):** Contact details, owner/employee, total calls, total duration, last call timestamp, deal-close count, current deal status, `Close Deal` / `Reopen Deal` action.
- **Rules:** Closing requires outcome (`CLOSED_WON` / `CLOSED_LOST`), timestamp, and optional/configured reason; reopening preserves full `OpportunityStatusHistory`.

### 2.5 Recordings, Transcription & AI Insights (`/recordings`; spec logical flows `/ai/transcribe`, `/ai/insights`) — Phase 6/7 (`REC-001..012`, `AI-001..017`, `ASEC-001..008`)
- **Table Columns (Screenshot-derived):** `Date`, `Employee`, `Phone Number`, `Contact`, `Call Duration`, `Status` (`Pending`, `Queued`, `Processing`, `Completed`, `Failed`, `No Voice`, `Cancelled`), `Score` (P1/optional), actions: `Transcribe`, `Play`, `View`.
- **Detail View:** Clearly separates verbatim **Transcript** (timestamped segments, language, provider/model version) from **AI-Generated Interpretation** (summary, conversation purpose, customer intent, key topics, objections/concerns, commitments, suggested next steps, explainable scorecard in P1).
- **Controls:** Explicit AI-generated disclaimer, "Flag Inaccuracy" feedback action (`AI-012`), bounded retry for eligible failures (`AI-008`), duplicate-job guard (`AI-004`).

### 2.6 Reports (`/reports`) — Phase 5 (Summary) & P1 Tabs (`RPT-001..012`, `EXC-001..005`)
- **Tabs (Screenshot-derived):**
  - **P0:** `Summary`, `Call History`
  - **P1:** `Analysis`, `Day-wise Analysis`, `Hourly Analysis`, `Monthly Report`, `Never Attended`, `Not Pickup by Client`, `Unique Clients`
- **Filters (shared across cards, charts, tables, exports):** `Employee`, `From Date`, `To Date`, `Call Type`, `Exclude Phone Numbers`.
- **Summary Components:** Call Type Summary (incoming, outgoing, missed, rejected, blocked — counts & duration), Key Metrics (`Never Attended`, `Not Picked Up by Client`, `Connected Calls`, `Unique Clients`, `Working Hours`), Call Distribution Chart, Employee Summary Table (total calls/duration, connected calls, avg connected duration, working/non-working hours, unique clients, breakdown by call outcome).
- **Excluded Numbers Management:** Admin/authorized view to manage excluded phone numbers (`EXC-001..005`; scope `TBD-008` / `TBD-021`).

### 2.7 Integrations (`/integrations`) — Phase 8 (`INT-001..015`, `API-001..012`)
- **Header Health Counters:** `Active Connections`, `Delivered (24h)`, `Failed (24h)`, `In Queue`.
- **Tabs:** `Connections`, `Delivery Log` (attempts, status, latency, safe errors, replay action), `Developers / API Reference` (versioned webhook payloads, HMAC signature verification guide).
- **Catalog:**
  - **P0:** Custom Signed HTTPS Webhook (SSRF-validated, secret never shown after creation, pause/rotate/test/disconnect).
  - **P1:** LeadSquared, Zoho CRM (via Zoho Flow), Odoo, B2B Bricks, Zapier, Pabbly Connect, Make.

### 2.8 Organization: Employees (`/org/employees`), Devices (`/org/devices`), Audit Logs (`/org/audit`) — Phase 2/3 (`ORG-*`, `DEV-*`, `AUD-*`)
- **Employees:** Member list, role assignment, invite employee (single-use expiring token), activate/deactivate membership (blocks last-owner removal).
- **Devices:** Enrolled Android devices (`device_id`, model, OS version, app version, assigned employee, `PENDING_PAIRING` / `ACTIVE` / `INACTIVE` / `REVOKED`, last seen, last sync), generate short-lived pairing token, revoke device credential.
- **Audit Logs:** Append-only filterable security & state-change log (`AUD-001..006`).

### 2.9 Settings (`/settings`) — Phase 2 / 6 / 10 (`SET-001..008`, `ORG-003`, `TBD-004`, `TBD-017`)
- **Tabs:** `Organization`, `Change Password`, `Call Recording Policy & Consent` (Phase 6), `Subscription` link, `Data Retention & Ops` (Phase 10), `Email Notifications` (`SET-006` confirmed P1 per `R-04`).
- **Organization Fields:** Company name, immutable `organization_code`, industry, team size, website URL, GST/tax ID, address, city, state, country, postal code, IANA timezone, locale, currency, working start/end hours, break duration, **phone-number masking toggle (`CALL-016` P0 per `R-05`)**.

### 2.10 Billing (`/billing`, `/billing/subscription`, `/billing/invoices`, `/billing/payments`) — Phase 9 (`BILL-001..015`)
- **Subscription:** Current plan, billing cadence, status, user seats, renewal date, storage/transcription quota meters, available plans (Starter/Growth/etc.), add-on packs (`P1`), add users/upgrade/cancel actions.
- **Payments & Invoices:** Payment history table (`Created`, `Pending`, `Paid`, `Failed`, `Refunded`, `Partially Refunded`), GST-aware invoices (invoice number, date, subtotal, GST breakdown, total, currency, status, payment method, authenticated short-lived PDF download).

---

## 3. Approved Role-Permission Capability Matrix (`TBD-009`)

Legend: `Y` = Allowed, `Team` = Configured team scope, `Own` = Own/assigned records only, `-` = Denied by default.

| Capability | Owner | Admin | Manager | Employee | Billing User | Platform Support |
|---|---|---|---|---|---|---|
| `calls.read.organization` | Y | Y | - | - | - | Audited / Time-bound |
| `calls.read.team` | Y | Y | Team | - | - | - |
| `calls.read.own` | Y | Y | Y | Own | - | - |
| `recordings.read` / `play` | Y | Y | Team | Own | - | Restricted/Denied |
| `recordings.delete` | Y | Y | - | - | - | - |
| `transcripts.read` / `create` | Y | Y | Team | Own | - | - |
| `contacts.manage` | Y | Y | Team | Own | - | - |
| `followups.manage` | Y | Y | Team | Own | - | - |
| `opportunities.manage` | Y | Y | Team | Own | - | - |
| `reports.read` | Y | Y | Team | Own | - | - |
| `exports.create` | Y | Y | Team | Own | Billing data only | - |
| `members.manage` | Y | Y (except Owner) | - | - | - | - |
| `devices.manage` | Y | Y | - | Self-pair only | - | - |
| `integrations.manage` | Y | Y | - | - | - | - |
| `billing.manage` | Y | - (Owner/Billing) | - | - | Y | - |
| `audit.read` | Y | Y | - | - | - | Audited |

---

## 4. Core User Flows Summary (SRS §9 `UC-01`–`UC-10`)

1. **`UC-01` Owner Creates Organization:** Register/Login → Enter Org Profile & Timezone → Backend creates Organization, Owner Membership, and unique non-secret `organization_code` → Audit logged.
2. **`UC-02` Admin Invites Employee:** Enter email/role → Validate role authority → Create single-use expiring hashed token → Send via email provider → Invitee accepts → Membership becomes `ACTIVE`.
3. **`UC-03` Employee Pairs Android Device:** Employee signs in → Requests short-lived pairing token → App submits token + device metadata → Backend binds device & issues revocable `DeviceCredential`.
4. **`UC-04` Device Synchronizes Call Events:** App captures permitted call event → Assigns client `event_uuid` → Persists to local Room DB → WorkManager uploads batch → Backend validates device/tenant/idempotency → Stores new events, acks duplicates safely.
5. **`UC-05` Employee Adds Follow-up from Call:** Open Call Detail → Link/create Contact → Add attributed note + Follow-up (UTC converted from org timezone) → Timeline & Audit updated.
6. **`UC-06` Manager Closes Opportunity:** Open Deal → Click Close Deal → Select `CLOSED_WON` or `CLOSED_LOST` + close reason → Backend validates transition & appends `OpportunityStatusHistory`.
7. **`UC-07` User Starts Transcription:** Select eligible uploaded recording → Request transcription → Backend validates permission/quota & checks idempotency → Enqueues job → Worker fetches audio from S3 → Calls AI service → Validates transcript & structured insight schema → Marks `COMPLETED` (or `NO_VOICE` / `FAILED`).
8. **`UC-08` Admin Configures Custom Webhook:** Select Custom Webhook → Enter HTTPS URL & events → Backend validates against SSRF/private IPs (`INT-013`) → Generates encrypted signing secret → Admin tests connection → Outbound business events dispatch via durable retry queue.
9. **`UC-09` Owner Purchases Plan:** Select plan/add-on → Backend creates payment gateway session → User pays on gateway → Signed server webhook received & verified idempotently → Subscription entitlements updated & GST invoice generated.
10. **`UC-10` User Exports Report:** Select filters & format → Backend enforces user's tenant/RBAC scope → Creates async `ExportJob` → Worker builds file & saves to private S3 → User downloads via short-lived signed URL.
