# Domain Glossary, Lifecycle States, Initial ERD & Metric Definitions

**Phase:** Phase 0 Baseline  
**Sources:** PRD v2.0 (§5.3–§5.7, §10) & SRS v1.0 (§1.5, §3.5–§3.11, §5, §10, Appendix B)  
**Status:** Glossary/ERD baseline ready; **Phase 5 (`TBD-007`, `TBD-008`, `TBD-021`, `TBD-022`) formulas approved by Product Owner.**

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

> **Approved Phase 5 Baseline:** All formulas, org-timezone shift boundaries, null rules, and excluded-number rules below are formally approved by the Product Owner for Phase 5.

| Metric | Status | Approved Definition | Null / Edge-Case Rule |
|---|---|---|---|
| **Total Calls** | `APPROVED (TBD-007)` | Count of valid, non-duplicate `CallEvent` rows matching active filters inside org timezone window, excluding `excluded_phone_numbers`. | Includes `INCOMING`, `OUTGOING`, `MISSED`, `REJECTED`, `BLOCKED`, `UNKNOWN` unless filtered by `callType`. |
| **Connected Calls** | `APPROVED (TBD-007)` | Calls where `call_type IN ('INCOMING', 'OUTGOING')` AND `duration_seconds > 0`. | `duration_seconds == null` or `<= 0` is NOT connected. |
| **Unique Clients** | `APPROVED (TBD-007)` | Distinct client identity key (`contact_id` if linked, else `phone_normalized`, else `phone_original`) over matching calls in the selected window. | Multiple phone numbers linked to the same Contact count as `1` unique client. |
| **Never Attended** | `APPROVED (TBD-007)` | Incoming calls (`MISSED`, `REJECTED`, or `INCOMING` with `duration_seconds <= 0`) for a client key where no subsequent `Connected Call` occurs for that client key inside the selected window. | Checked chronologically by `event_timestamp` within the selected date window. |
| **Not Picked Up by Client** | `APPROVED (TBD-007)` | `OUTGOING` calls with `duration_seconds IS NULL OR duration_seconds == 0`. | Zero/null outgoing duration represents unanswered outbound attempt. |
| **Working Hours** | `APPROVED (TBD-022)` | Calls whose `event_timestamp` converted to org IANA timezone falls inside `[working_start_time, working_end_time)`; shift capacity reflects schedule minus `break_duration_minutes`. | Never inferred solely from call duration (`RPT-012`). |
| **Non-working Hours** | `APPROVED (TBD-022)` | Calls whose org-timezone local time falls outside `[working_start_time, working_end_time)`. | Evaluated on call `event_timestamp` in org timezone. |
| **Average Connected Call Duration** | `APPROVED (TBD-007)` | `SUM(duration_seconds for Connected Calls) / NULLIF(COUNT(Connected Calls), 0)`. | Returns `0` (`00:00`) when there are zero connected calls. |
| **Deal Conversion Rate** | `APPROVED (TBD-007)` | `COUNT(CLOSED_WON) / NULLIF(COUNT(CLOSED_WON) + COUNT(CLOSED_LOST), 0)`. | Open/reopened deals excluded from denominator; returns `0.0%` when closed total is `0`. |
| **Total Clients (Opportunities)** | `APPROVED (TBD-007)` | Count of distinct contacts linked to opportunities matching current filters. | Excludes deleted/merged tombstones via canonical `contact_id`. |
| **Excluded Phone Numbers Scope** | `APPROVED (TBD-008, TBD-021)` | **Reports & report exports only (`EXC-003`):** Excluded numbers are omitted retroactively from Reports and report exports while remaining visible in Call Logs and Contacts. | Managed by `OWNER` and `ADMIN` only (`SETTINGS_MANAGE`). |
