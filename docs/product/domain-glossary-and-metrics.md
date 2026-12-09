# Domain Glossary, Lifecycle States, Initial ERD & Metric Definitions

**Phase:** Phase 0 Baseline  
**Sources:** PRD v2.0 (§5.3–§5.7, §10) & SRS v1.0 (§1.5, §3.5–§3.11, §5, §10, Appendix B)  
**Status:** Glossary/ERD baseline ready; **`TBD-008`/`TBD-021`/`TBD-022` approved; remaining `TBD-007` Metric Formulas require PO approval before Phase 5.**

---

## 1. Domain Glossary

| Term | Definition |
|---|---|
| **Organization (Tenant)** | Isolated customer workspace; every tenant-owned record carries `organization_id`. |
| **Organization Code** | Unique, immutable, human-readable workspace identifier used for pairing/identification — **never** an authentication secret (`ORG-011`, `BR-002`). |
| **User** | Global identity (email/password/MFA status) that may hold memberships across one or more organizations (`ORG-008`). |
| **Membership** | Binds a `User` to an `Organization` with a role (`Owner`, `Admin`, `Manager`, `Employee`, `Billing User`), team scope, and status. |
| **Device** | Enrolled Android app installation bound to a user and organization (`DeviceCredential` is revocable and never hardcoded in APK). |
| **Call Event** | Immutable device-reported incoming, outgoing, missed, rejected, or blocked call record identified idempotently by `event_uuid`. |
| **Contact** | Customer/person record with original and E.164-normalized phone number(s), tags, lead status, and timeline. |
| **Lead Status** | Configurable sales progression state (e.g., `New`, `Contacted`, `Interested`, `Qualified`, `Not Interested`, `Converted`). |
| **Follow-up** | Scheduled action tied to a contact/call, assigned to an owner, stored in UTC and displayed in org timezone. |
| **Opportunity / Deal** | Tracked revenue/conversion record (`OPEN`, `CLOSED_WON`, `CLOSED_LOST`, `REOPENED`) with immutable transition history. |
| **Recording** | Private S3 object metadata associated with a call or permitted uploaded audio source (never assumed available on all devices). |
| **Transcript** | Verbatim speech-to-text output with optional timestamped segments, detected language, and provider/model version. |
| **AI Insight** | Advisory structured output (summary, intent, topics, objections, commitments, next steps, optional score) strictly separated from raw transcript. |
| **Excluded Phone Number** | Configured phone number excluded from reports (and optionally logs/AI/exports pending `TBD-008` / `TBD-021`). |

---

## 2. Lifecycle State Machines (SRS §10)

### 2.1 Transcription Job (`AI-002`)

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> QUEUED
    QUEUED --> PROCESSING
    PROCESSING --> COMPLETED
    PROCESSING --> FAILED
    PROCESSING --> NO_VOICE
    PROCESSING --> CANCELLED
    PENDING --> CANCELLED
    QUEUED --> CANCELLED
    FAILED --> QUEUED: "Authorized retry within policy"
```

### 2.2 Opportunity / Deal (`DEAL-003`)

```mermaid
stateDiagram-v2
    [*] --> OPEN
    OPEN --> CLOSED_WON
    OPEN --> CLOSED_LOST
    CLOSED_WON --> REOPENED
    CLOSED_LOST --> REOPENED
    REOPENED --> CLOSED_WON
    REOPENED --> CLOSED_LOST
```

### 2.3 Webhook Delivery & Export Job (`INT-008..011`, `EXP-005`)

```mermaid
stateDiagram-v2
    [*] --> QUEUED
    QUEUED --> SENDING
    SENDING --> DELIVERED
    SENDING --> RETRY_SCHEDULED
    RETRY_SCHEDULED --> SENDING
    SENDING --> DEAD_LETTER: "Retries exhausted"
    DEAD_LETTER --> QUEUED: "Manual authorized replay"
```

```mermaid
stateDiagram-v2
    [*] --> EXP_QUEUED
    EXP_QUEUED --> EXP_PROCESSING
    EXP_PROCESSING --> EXP_COMPLETED
    EXP_PROCESSING --> EXP_FAILED
    EXP_COMPLETED --> EXP_EXPIRED
```

### 2.4 Device Lifecycle (SRS §10.5)

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAIRING
    PENDING_PAIRING --> ACTIVE: "Valid short-lived pairing token"
    ACTIVE --> INACTIVE: "Inactivity policy (non-revoked)"
    INACTIVE --> ACTIVE: "Successful sync"
    ACTIVE --> REVOKED: "Admin revocation (permanent block)"
    INACTIVE --> REVOKED
```

---

## 3. Initial Logical Entity-Relationship Model

> Synthesizes PRD §10 and SRS §5.1. Note: `NotificationPreference` appears in PRD §10 and SRS `SET-006`, though omitted from SRS §5.1 table — included below for reconciliation.

```mermaid
erDiagram
    ORGANIZATION ||--o{ MEMBERSHIP : has
    USER ||--o{ MEMBERSHIP : holds
    ORGANIZATION ||--o{ INVITATION : issues
    ORGANIZATION ||--o{ DEVICE : owns
    USER ||--o{ DEVICE : operates
    DEVICE ||--o{ DEVICE_CREDENTIAL : authenticates_with

    ORGANIZATION ||--o{ CALL_EVENT : owns
    DEVICE ||--o{ CALL_EVENT : reports
    USER ||--o{ CALL_EVENT : assigned_to
    ORGANIZATION ||--o{ CONTACT : owns
    CALL_EVENT }o--o{ CALL_CONTACT : matches
    CONTACT ||--o{ CALL_CONTACT : links
    CALL_EVENT ||--o{ CALL_NOTE : has
    CONTACT ||--o{ FOLLOW_UP : schedules
    CALL_EVENT ||--o{ FOLLOW_UP : triggers

    ORGANIZATION ||--o{ OPPORTUNITY : tracks
    CONTACT ||--o{ OPPORTUNITY : associated_with
    OPPORTUNITY ||--o{ OPPORTUNITY_STATUS_HISTORY : records

    CALL_EVENT ||--o| RECORDING : has_optional
    RECORDING ||--o{ TRANSCRIPT_JOB : spawns
    RECORDING ||--o{ TRANSCRIPT : produces
    TRANSCRIPT ||--o| AI_INSIGHT : derives

    ORGANIZATION ||--o{ EXCLUDED_PHONE_NUMBER : excludes
    ORGANIZATION ||--o{ INTEGRATION : configures
    INTEGRATION ||--o{ WEBHOOK_DELIVERY : delivers
    ORGANIZATION ||--o{ WEBHOOK_EVENT : emits
    WEBHOOK_EVENT ||--o{ WEBHOOK_DELIVERY : tracks

    PLAN ||--o{ SUBSCRIPTION : defines
    ORGANIZATION ||--|| SUBSCRIPTION : holds
    ORGANIZATION ||--o{ PAYMENT : pays
    PAYMENT ||--o| INVOICE : generates
    ORGANIZATION ||--o{ EXPORT_JOB : requests
    ORGANIZATION ||--o{ AUDIT_LOG : audits
    ORGANIZATION ||--o{ NOTIFICATION_PREFERENCE : configures
```

---

## 4. Metric Formula Dictionary (`TBD-007`, `TBD-008`, `TBD-021`, `TBD-022`)

> **WARNING (SRS §3.10 lines 1397–1435):** No report calculation may be implemented until the Product Owner formally approves each formula, timezone boundary rule, null handling, and sample fixtures. The candidates below are **proposals for PO sign-off**, not approved rules.

| Metric | Status | Proposed Candidate Definition (For PO Decision) | Key Edge Cases to Confirm |
|---|---|---|---|
| **Total Calls** | `TBD-007` | Count of valid, non-duplicate `CallEvent` rows matching active filters (within org timezone date range), excluding `EXCLUDED_PHONE_NUMBER` entries. | Include `UNKNOWN` type? Exclude `BLOCKED`? |
| **Connected Calls** | `TBD-007` | Calls where `call_type IN ('INCOMING', 'OUTGOING')` AND `duration_seconds > 0` (or `>= threshold` e.g., 1s). | Does `duration_seconds == 0` count as connected or unanswered? |
| **Unique Clients** | `TBD-007` | `COUNT(DISTINCT COALESCE(contact_id::text, phone_normalized, phone_original))` over matching calls in the selected date window. | Should two numbers belonging to one Contact count as 1 unique client? |
| **Never Attended** | `TBD-007` | Incoming calls (`MISSED` or `REJECTED` or incoming `duration_seconds == 0`) for a client phone/contact where the employee/org has **no subsequent connected call** within the selected date window (or within X hours). | Org-wide vs per-employee? Window boundary vs all-time? |
| **Not Picked Up by Client** | `TBD-007` | Outgoing calls (`OUTGOING` with `duration_seconds == 0` or device unanswered state) where the client did not answer. | Distinguish client unanswered vs employee aborted before ringing? |
| **Working Hours** | `APPROVED (TBD-022)` | **Schedule-based:** calls (or eligible activity) occurring inside configured org `working_start_time..working_end_time` (minus configured break duration, in org IANA timezone). *(Honors `RPT-012`.)* | Confirm weekend/holiday schedule & call-spanning-shift-boundary rule before Phase 5 fixtures. |
| **Non-working Hours** | `APPROVED (TBD-022)` | Calls occurring outside the approved `Working Hours` schedule window (including break window if excluded, or outside start/end hours) in org timezone. | Confirm whether break duration counts as non-working time or excluded. |
| **Average Connected Call Duration** | `TBD-007` | `SUM(duration_seconds for Connected Calls) / NULLIF(COUNT(Connected Calls), 0)` displayed in `mm:ss`. | Exclude `0s` calls via `Connected Calls` rule? |
| **Deal Conversion Rate** | `TBD-007` | **Option A:** `COUNT(CLOSED_WON) / NULLIF(COUNT(CLOSED_WON) + COUNT(CLOSED_LOST), 0)`. **Option B:** `COUNT(CLOSED_WON) / NULLIF(Total Opportunities in date basis, 0)`. | Confirm denominator (`Closed Total` vs `All Created/Active Deals`) and date basis (`created_at` vs `actual_close_date`). |
| **Total Clients (Opportunities)** | `TBD-007` | Count of distinct contacts linked to opportunities matching current filters. | Include contacts without opportunities? |
| **Excluded Phone Numbers Scope** | `APPROVED (TBD-008, TBD-021)` | **Reports & Analytics only (`EXC-003`):** Excluded numbers are filtered out of Reports (`RPT-*`) and report exports, while remaining visible in Call Logs, Contacts, and AI workflows (subject to RBAC). | Confirm whether excluding a number applies retroactively to historical report queries (recommended: yes). |
