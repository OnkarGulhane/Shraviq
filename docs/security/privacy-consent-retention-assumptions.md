# Privacy, Consent, Retention Assumptions & PRD/SRS Reconciliation

**Phase:** Phase 0 Baseline  
**Sources:** PRD v2.0 (§9.5, §19) & SRS v1.0 (§5.3, §5.4, §6.5, §15)  
**Status:** Draft for Product Owner & Legal Review

---

## 1. Data Classification Baseline (SRS §5.3)

| Classification | Examples | Required Controls |
|---|---|---|
| **Public** | Marketing pages, public pricing | Standard integrity controls |
| **Internal** | Non-sensitive app config, plan definitions | Authenticated access |
| **Confidential** | Organization profile, employee details, contact PII, call metadata | Strict tenant isolation (`organization_id`), TLS, encryption at rest, RBAC, optional phone masking (`CALL-016`) |
| **Highly Sensitive** | Audio recordings, transcripts, AI insights, auth/refresh tokens, device secrets, integration secrets, payment/gateway references | Separate fine-grained permissions (`NFR-PRIV-003`), short-lived signed URLs, envelope/app encryption for stored secrets, redacted logs (`NFR-SEC-013`), explicit retention/deletion |

---

## 2. Recording Notice, Consent & Legal Assumptions (`TBD-003`, `TBD-004`)

1. **No Silent / Covert Recording (`DEV-015`):** The Android app shall never bypass OS security or record silently without clear notice/consent controls.
2. **Metadata-Only Resilience (`DEV-014`):** Core workflows (Call Logs, Contacts, Follow-ups, Opportunities, Reports) must work cleanly with call metadata alone if recording is unavailable or legally disabled for a tenant.
3. **Approved MVP Consent Workflow (`TBD-004` — Phase 6 PO Decision):**
   - Organization-level `recording_enabled` toggle, admin-editable `recording_consent_notice` copy, and mandatory `consent_attested = true` check before issuing upload sessions or completing uploads.
   - Explicit consent/source/retention metadata (`consent_attested`, `consent_notice_snapshot`, `source_type`, `retention_state`) persisted on every `Recording` record (`PRD §10`, `REC-001`, `REC-008`).
   - Clear separation between `USER_UPLOAD` external audio, `AUTHORIZED_DEVICE_SYNC`, and `ADMIN_IMPORT` sources (external legal counsel review remains required prior to commercial compliance claims in Phase 10).
4. **Compliance Claim Boundary (`NFR-PRIV-007`):** Do not advertise legal compliance (DPDP Act, Indian telecom/DOT rules, GST compliance) until external legal and tax reviews are formally signed off.

---

## 3. Data Retention & Deletion Policy Matrix (`TBD-017`)

> All retention durations are `TBD` pending Product Owner + Legal sign-off. Deletion workflows must purge or schedule purge of **both** PostgreSQL metadata and private S3 objects (`DATA-009`), respecting explicit legal holds or statutory tax retention.

| Data Category | Proposed Default Consideration (Needs Approval) | Hard Delete vs. Anonymize | Statutory / Legal Hold Exception |
|---|---|---|---|
| **Call Metadata (`CallEvent`)** | `TBD` (e.g., 12–36 months or active subscription + grace) | Soft-delete → scheduled purge on tenant offboarding | Explicit legal hold if flagged |
| **Audio Recordings (`Recording`)** | `TBD` (shorter than metadata, e.g., 90–180 days, or plan-based) | Delete S3 object + mark purged | Legal hold |
| **Transcripts & Segments** | `TBD` (aligned with or longer than audio) | Delete with recording or separate schedule | Legal hold |
| **AI Insights** | `TBD` (aligned with transcript or CRM history) | Delete with transcript | — |
| **Async Export Files (`ExportJob`)** | Short-lived (e.g., 24h–7 days after completion -> `EXPIRED`) | Auto-delete S3 object via bucket lifecycle + worker | None |
| **Invoices & Payment Records** | Statutory tax retention (e.g., 8 years under Indian GST/accounting rules — verify with CA/legal) | Retain per law even after org cancellation | Statutory requirement |
| **Audit & Security Logs** | `TBD` (e.g., 1–7 years; append-only for normal users) | Immutable archive / scheduled purge | Security/forensic hold |
| **Webhook Delivery Logs** | `TBD` (e.g., 30–90 days) | Rolling purge | — |

---

## 4. AI Subprocessor & Data-Use Commitments (`AI-016`, `NFR-PRIV-005`, `NFR-PRIV-006`)

- Customer audio and transcripts **shall not** be used to train third-party or internal AI models unless explicit opt-in consent and approved data-processing terms exist.
- Only zero-retention / non-training enterprise API tiers should be selected when evaluating STT and LLM providers (`TBD-006`).
- Every AI provider used as a subprocessor must be documented before Phase 7 launch.

---

## 5. Indian Tax, GST & Billing Assumptions (`TBD-014`, `TBD-015`)

- GSTIN format validation (`SET-002`, `PRD §5.10`) does not constitute external GST verification unless separately integrated.
- Invoice numbering (`FY/ORG/SEQ`), CGST/SGST vs. IGST split based on seller vs. buyer state, currency rounding, proration on mid-cycle seat changes, and refund/credit-note rules must be confirmed with a CA/finance advisor before Phase 9 goes live.

---

## 6. PRD vs. SRS Reconciliation Items (Identified in Phase 0)

These discrepancies between PRD v2.0 and SRS v1.0 must be resolved and aligned before implementation reaches the respective phases:

| # | Area | PRD v2.0 | SRS v1.0 | Recommended Resolution for PO Approval |
|---|---|---|---|---|
| **R-01** | **Billing Priority (`BILL`)** | P0 = entitlement/data model; P1 = live gateway, add-ons, auto-invoices (`§4.1`, `§4.2`, `§5.9`) | `BILL-006..012` (payment session, callbacks, GST invoices, PDFs) marked **P0**, scheduled in **Phase 9** (`§3.13`, `§14`) | **`APPROVED`:** Launch MVP-1 after Phase 5/7 with seeded/manual plan entitlements (`P0`); live payment gateway & GST invoices ship in Phase 9 (`P1`). |
| **R-02** | **Webhook Event Names** | `deal.closed` (`§5.8` line 333) | `opportunity.status_changed` + `followup.created` (`§3.12` lines 1540–1542) | **`APPROVED`:** Standardize on SRS event names (`opportunity.status_changed` + `followup.created`). |
| **R-03** | **Contact Merge Priority** | P0 (`§5.4` line 236, Phase 4 line 1017) | `CRM-006` marked **P1** (`§3.6` line 922) | **`APPROVED`:** Keep duplicate detection (`CRM-005`) in P0; audited contact merge (`CRM-006`) ships in **P1**. |
| **R-04** | **`NotificationPreference` Entity** | Listed in `§10` Initial Data Model & `§5.10` (P0) | `SET-006` marked **P1** and omitted from `§5.1` entity table | **`APPROVED`:** Keep `NotificationPreference` in logical ERD; deliver UI/notification workflows in **P1** (`SET-006`). |
| **R-05** | **Phone Number Masking Setting** | Mentioned in `§5.3` Call Logs | `CALL-016` marked **P0** (`should`), absent from `ORG-003`/`SET-*` | **`APPROVED`:** Add `phone_masking_enabled` (and format rule) to Organization Settings (`P0`). |
| **R-06** | **Appendix A Duplicate Entry** | `Opportunities Closed` listed twice (`§Appendix A` lines 1319 & 1324) | Single clean entry | Clean editorial duplicate on next PRD revision. |
