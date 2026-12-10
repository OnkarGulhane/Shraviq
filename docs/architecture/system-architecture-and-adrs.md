# System Architecture & Architecture Decision Records (ADRs)

**Phase:** Phase 0 Baseline  
**Sources:** PRD v2.0 (§6, §7, Appendix B) & SRS v1.0 (§2, §4.2, §6.3, §6.7, §11)

---

## 1. High-Level System Context & Deployment Topology

```mermaid
flowchart TB
    subgraph Clients["Client Applications"]
        Web["Web Client (Next.js / TypeScript)<br/>Hosted: Vercel"]
        Android["Android Companion App (Kotlin / Room / WorkManager)<br/>Physical Android Devices"]
    end

    subgraph CorePlatform["Core Backend & Async Processing (Dockerized on Render)"]
        API["Core Backend API<br/>Java 21 / Spring Boot 3.x Modular Monolith<br/>REST /api/v1 + OpenAPI"]
        Worker["Background Worker Process<br/>Exports, Signed Webhooks, Notifications, Retention"]
        AISvc["AI / Media Service (Phases 6-7)<br/>Python / FastAPI (Internal Only)"]
    end

    subgraph DataInfra["Managed External Infrastructure (Provider-Portable)"]
        PG["Managed PostgreSQL<br/>Tenant-Scoped Relational Store (Flyway)"]
        S3["Private S3-Compatible Object Storage<br/>Audio, Exports, Invoice PDFs"]
        Queue["Durable Queue / Redis<br/>Async Jobs & Rate Coordination"]
    end

    subgraph ExternalProviders["External Adapters"]
        AIExt["STT & LLM Providers"]
        PayExt["Payment Gateway (Signed Webhooks)"]
        EmailExt["Transactional Email Provider"]
        CRMExt["Customer CRM / Webhook Receivers (HTTPS)"]
    end

    Web -->|"HTTPS JSON /api/v1"| API
    Android -->|"HTTPS JSON /api/v1 (Device Token)"| API
    Web -.->|"Short-lived Signed Upload/Download"| S3
    Android -.->|"Short-lived Signed Audio Upload"| S3

    API --> PG
    API --> S3
    API --> Queue
    API --> PayExt
    API --> EmailExt

    Queue --> Worker
    Worker --> PG
    Worker --> S3
    Worker --> CRMExt
    Worker --> EmailExt
    Worker -->|"Internal Authenticated Contract"| AISvc
    AISvc --> S3
    AISvc --> AIExt
```

### Portability Guarantees (`PRD §7.8`, `SRS §11.4`)
- No domain logic lives in Vercel Serverless Functions or Render-specific SDKs.
- All persistent backend/worker/AI units build as standard Docker images.
- Standard PostgreSQL SQL (no proprietary DB lock-in unless approved by ADR).
- Object storage (`StoragePort`), queue (`JobQueuePort`), email (`EmailPort`), payments (`PaymentGatewayPort`), and AI providers (`SpeechToTextPort`, `LlmInsightPort`) remain behind backend interfaces.

---

## 2. Architecture Decision Records (ADRs)

### ADR-001: Modular Monolith First for Core Backend
- **Status:** `Accepted` (per PRD §6.2 & SRS §2.1)
- **Decision:** Build the core backend in Java 21 + Spring Boot 3.x as a modular monolith separated by domain packages (`identity`, `organization`, `device`, `calls`, `crm`, `deals`, `reports`, `recording`, `transcription`, `integrations`, `billing`, `audit`). Background worker shares domain contracts or runs from the same codebase; Python/FastAPI AI service is introduced separately only when Phases 6–7 begin.
- **Rationale:** Prevents premature microservices overhead, simplifies ACID transactions across tenant boundaries, and keeps Render operational costs low during early phases.

### ADR-002: Web Authentication Transport (`HttpOnly` Cookies vs. Bearer Tokens)
- **Status:** `Approved`
- **Decision:** Use **Short-lived Access Bearer Token held in browser memory + `HttpOnly`, `Secure`, `SameSite` Refresh Cookie** for Web (`apps/web`), and independent revocable `DeviceCredential` / device-scoped bearer tokens for Android (`DEV-004`).
- **Rationale:** Protects refresh credentials against XSS via `HttpOnly` cookie attributes, avoids storing long-lived bearer secrets in `localStorage`/`sessionStorage`, and keeps Vercel-to-Render `/api/v1` API requests clean. Refresh endpoint (`/auth/refresh`, `/auth/logout`) must enforce strict origin checks / CSRF protection and refresh-token rotation with reuse detection (`AUTH-005`).

### ADR-003: Multi-Organization Active Context & Instant Revocation
- **Status:** `Proposed (Phase 0/2)`
- **Context:** Users have global identities (`User`) and can belong to multiple organizations (`ORG-008`). Deactivated members must lose access immediately or within the session revocation window (`ORG-007`).
- **Decision Proposal:** Every authenticated request carries an explicit active organization claim/header validated against a cached/DB-backed active `Membership` + session `token_version` (or revocation table). Client-supplied `organization_id` headers are validated against membership on every request (`ORG-010`), never trusted blindly.

### ADR-004: Durable Queue & Rate-Limit Store (`TBD-010`)
- **Status:** `Approved`
- **Decision:** Start with a **PostgreSQL transactional outbox / durable job queue** (using `SKIP LOCKED` / transactional outbox pattern) in Phases 1–5, and add **Redis** later when multi-instance scaling, distributed rate limiting, or high-throughput job coordination warrants it.
- **Rationale:** Minimizes Render service sprawl and cost in early phases while guaranteeing transactional consistency between domain mutations and queued events (`INT-005`, `EXP-003`, `REC-006`). Queue operations sit behind `JobQueuePort` so switching to Redis or another broker requires zero business-logic rewrites.

### ADR-005: Private S3-Compatible Object Storage (`TBD-011`)
- **Status:** `Approved`
- **Decision:** Target **Cloudflare R2** (private S3-compatible bucket, zero egress fees) behind `StoragePort` abstraction.
- **Constraint:** Must support S3 v4 presigned PUT/GET URLs, server-side encryption, strict private-only access (`REC-010`), and object lifecycle/deletion policies.

### ADR-006: Managed PostgreSQL & Transactional Email Providers (`TBD-012`, `TBD-013`)
- **Status:** `Approved`
- **Approved PostgreSQL (`TBD-012`):** **Render Managed PostgreSQL** (standard PostgreSQL 16+, Flyway migrations, automated backups; vendor-portable via standard JDBC/SQL).
- **Approved Email Provider (`TBD-013`):** **Resend HTTP API adapter** behind `EmailPort` (with safe mock/console adapter for local/test environments).

### ADR-007: Android Call-Event Capture & Recording Feasibility (`TBD-002`, `TBD-003`)
- **Status:** `Approved (Phase 3 Baseline)`
- **Target Range (`TBD-002`):** **Android 10+ (API 29) to Android 15 (targetSdk 35)** across Samsung, Xiaomi, OnePlus, and Stock Android devices.
- **Distribution Channel:** **Private Enterprise APK / Managed Google Play** (`READ_CALL_LOG` permitted with org consent and clear in-app disclosure).
- **Approved MVP Strategy (`TBD-003`):** **Call metadata first + user-uploaded recordings**. Android device-captured call recording remains disabled/marked unsupported (`DEV-006`, `DEV-014`) unless explicitly verified per device/OS combination with legal consent (`TBD-004`).

### ADR-008: AI STT/LLM Providers & Prompt-Injection Isolation (`TBD-005`, `TBD-006`, `ASEC-001..008`)
- **Status:** `Approved (Phase 6/7 Vendor Lock: Deepgram STT + OpenAI LLM; Language = English)`
- **Approved Providers (`TBD-006`):** **Deepgram** (STT via `TranscriptionPort`) + **OpenAI** (LLM summarization/insights in Phase 7; OpenAI Whisper also supported behind `TranscriptionPort`), paired with deterministic `mock` adapters for local/offline verification.
- **Approved Initial Language (`TBD-005`):** **English** for MVP-1 transcription and AI evaluation. Hindi, Marathi, and code-switched Hinglish/Minglish move to P1/P2 expansion.
- **Security Controls:** Transcript text enters strictly inside a delimited untrusted data block; LLM has **zero** tools, DB access, or network access; output must pass strict Pydantic JSON schema validation before persistence.

### ADR-009: Phase 4 CRM Contacts, Configurable Lead Statuses, Audited Merge & Opportunity State Machine (`CRM-*`, `DEAL-*`)
- **Status:** `Approved (Phase 4 Baseline)`
- **Contacts & Normalization:** Contacts support one or more phone numbers (`contact_phones`) preserving raw original input alongside E.164 normalization (`PhoneNumberUtils`) for call auto-matching (`CRM-004`) and non-blocking potential duplicate detection (`CRM-005`).
- **Audited Merge (`CRM-006`):** Merging transfers secondary phones, notes, follow-ups, linked call events, and opportunities onto the survivor contact while soft-tombstoning the source contact (`merged_into_contact_id`) and recording both timeline and audit events.
- **Lead Statuses (`CRM-007`):** Default statuses (`New`, `Contacted`, `Interested`, `Qualified`, `Not Interested`, `Converted`) are seeded per organization and customizable by Owner/Admin (`SETTINGS_MANAGE`).
- **Opportunities / Deals (`DEAL-001`–`DEAL-011`):** Enforces valid `OPEN -> CLOSED_WON | CLOSED_LOST -> REOPENED` transitions requiring explicit outcome and reason on closure while retaining prior closure history in `opportunity_status_history`. Employees control own assigned deals, Managers control team deals, and Owners/Admins control org deals.

### ADR-010: Phase 5 Approved Reporting Formulas, Private StoragePort & Async Exports (`RPT-*`, `EXC-*`, `EXP-*`)
- **Status:** `Approved (Phase 5 Baseline)`
- **Consistent Reporting (`RPT-003`, `TBD-007`, `TBD-022`):** Single shared `ReportsService` evaluation engine computes Summary metrics, Call Type distribution, Employee Summaries (working/non-working hours per org schedule), and P1 breakdowns (`Day-wise`, `Hourly`, `Monthly`, `Never Attended`, `Not Picked Up`, `Unique Clients`) over matching RBAC-scoped `CallEvent` rows after filtering out `excluded_phone_numbers`.
- **Excluded Numbers (`EXC-001`–`EXC-005`):** Managed exclusively by Owner/Admin (`SETTINGS_MANAGE`), stores raw input + E.164 normalized value, writes audit logs, and filters **Reports & report exports only** retroactively.
- **Async Export Jobs (`EXP-001`–`EXP-007`, `TBD-020`):** Supports `CSV` and OpenXML `XLSX`. Requests up to `1,000` rows stream synchronously; larger requests (up to `100,000` rows) enqueue durable `export_jobs` (`QUEUED -> PROCESSING -> COMPLETED | FAILED | EXPIRED`) processed in background/worker mode, storing artifacts behind `StoragePort` (`ADR-005`) and issuing authenticated expiring download tokens (`24h` TTL).

### ADR-011: Phase 6 Recording Storage, Consent Attestation & Transcription Jobs (`REC-*`, `AI-001`–`AI-008`)
- **Status:** `Approved (Phase 6 Baseline)`
- **Consent & Policy (`TBD-004`, `DEV-015`):** Organizations manage `recording_enabled`, customizable `recording_consent_notice`, byte storage quotas (`REC-011`), and retention windows (`REC-009`). Every uploaded or device-synced recording requires explicit `consent_attested = true` and persists an immutable `consent_notice_snapshot`.
- **Private Storage & Validation (`REC-001`–`REC-012`):** Upload sessions validate permissions, quota, source capability, file size, MIME type, binary magic-byte signatures, and SHA-256 checksums before marking `AVAILABLE` behind `StoragePort` (`LocalPrivateStorageAdapter` or Cloudflare R2 `S3CompatibleStorageAdapter`). Playback uses short-lived expiring tokens with audit logging and no public URLs.
- **Async Transcription Jobs (`AI-001`–`AI-008`, SRS §10.1):** Supports `PENDING -> QUEUED -> PROCESSING -> COMPLETED | FAILED | NO_VOICE | CANCELLED`, duplicate active job prevention (`AI-004`), `FOR UPDATE SKIP LOCKED` worker claiming (`ADR-004`), bounded retry (`FAILED -> QUEUED`), and strict separation of verbatim `transcripts` from Phase 7 AI summaries (`AI-009`).

### ADR-012: Phase 7 AI Call Insights, Prompt-Injection Isolation & Human-in-the-Loop CRM Actions (`AI-009`–`AI-017`, `ASEC-001`–`ASEC-008`)
- **Status:** `Approved (Phase 7 Baseline)`
- **Architecture (`services/ai-service` + `services/api`):** Python FastAPI internal microservice (`services/ai-service`) encapsulates server-side prompt templates (`callos-insights-v1`), untrusted transcript XML fencing, OpenAI structured-output / deterministic mock extraction, Pydantic validation, and prompt-injection/secret-leak sanitizers; `services/api` connects via `CallInsightsPort` (`ai-service` HTTP, direct `openai`, or `mock` adapters).
- **Separation & Reproducibility (`AI-009`, `AI-012`, `AI-014`):** AI interpretations persist in `call_ai_insights` linked to immutable `transcripts`, recording `provider`, `model_version`, `prompt_template_version`, `schema_version`, `ai_generated=true`, and user inaccuracy flags.
- **Zero Autonomous Mutations (`ASEC-005`, `ASEC-006`):** AI has no DB, shell, or tool access and never mutates CRM/Deals directly; `suggested_next_steps` require explicit human approval through `/api/v1/recordings/{recordingId}/insights/apply-follow-up` guarded by `FOLLOWUPS_MANAGE` RBAC checks.

### ADR-013: Phase 8 Durable Signed Webhooks, Secret Encryption, SSRF Hardening & Prebuilt CRM Connectors (`INT-001`–`INT-015`, `R-02`, `TBD-016`)
- **Status:** `Approved (Phase 8 Baseline)`
- **Prebuilt Connector Selection (`TBD-016`, `INT-014`):** Integrates **`ZOHO_CRM_FLOW`** (Zoho CRM via Zoho Flow) as the first active prebuilt CRM connector, alongside **`ZAPIER`**, **`PABBLY_CONNECT`**, and **`MAKE`** automation webhook templates and **`CUSTOM_WEBHOOK`** (`P0`), while surfacing `LEADSQUARED`, `ODOO`, and `B2B_BRICKS` catalog descriptors cleanly.
- **Canonical Events (`R-02`, `INT-005`, `INT-015`):** All 6 business events (`call.created`, `call.updated`, `lead.status_changed`, `followup.created`, `opportunity.status_changed`, `transcript.completed`) publish versioned `PlatformBusinessEvent` records transactionally into durable `webhook_events` + `webhook_deliveries` (`QUEUED`) before outbound HTTP dispatch.
- **Secret Cryptography & Rotation (`INT-004`):** Signing secrets (`whsec_*`) and optional outbound bearer tokens are encrypted at rest with AES-256-GCM (`WebhookSecretCrypto`) and never returned in plaintext after initial creation or rotation.
- **SSRF & DNS-Rebinding Guard (`INT-013`, `NFR-SEC-011`):** `WebhookDestinationValidator` enforces HTTPS and blocks `localhost`, `.local`/`.internal`, loopback, RFC-1918 private, link-local, and cloud metadata (`169.254.169.254`) targets both during admin configuration and right before HTTP dispatch (`InetAddress` resolution check).
- **Signature Verification & Replay Protection (`INT-006`, `INT-007`):** Requests carry `X-CallOS-Event-Id`, `X-CallOS-Event-Type`, `X-CallOS-Schema-Version`, `X-CallOS-Timestamp`, and `X-CallOS-Signature: t=<epoch>,v1=<hex(HMAC-SHA256(secret, "<epoch>.<body>"))>`.
- **Retry & Replay State Machine (`INT-008`–`INT-011`, SRS §10.3):** Background workers claim queued/due deliveries via `FOR UPDATE SKIP LOCKED`, execute `QUEUED -> SENDING -> DELIVERED | RETRY_SCHEDULED | DEAD_LETTER` with bounded exponential backoff + jitter, record per-attempt HTTP status/latency/diagnostics, and allow Admin replay (`POST /api/v1/integrations/deliveries/{id}/replay`) creating a new attempt without overwriting history.

### ADR-014: Phase 9 Subscriptions, Verified Payment Callbacks, GST Tax Engine & Entitlement Enforcement (`BILL-001`–`BILL-015`, `UC-09`, `TBD-014`, `TBD-015`)
- **Status:** `Approved (Phase 9 Baseline)`
- **Plans & Independent Entitlements (`BILL-001`–`BILL-005`, `TBD-015`):** Defines seeded plans (`TRIAL`, `STARTER` at `INR 499/seat/mo`, `GROWTH` at `INR 999/seat/mo`) and capacity add-ons (`ADDON_STORAGE_10GB` at `INR 299/mo`, `ADDON_TRANSCRIPTION_500M` at `INR 499/mo`) decoupling seat count, storage bytes, and monthly transcription seconds.
- **Payment Gateway Adapter & Security (`BILL-006`–`BILL-008`, `BILL-014`, `TBD-014`):** `PaymentProviderPort` wraps **Razorpay** checkout orders/HMAC-SHA256 webhook verification alongside a deterministic `mock` adapter for offline verification. Redirecting from checkout (`payment.session`) NEVER alters entitlements; only server-verified idempotent webhook events (`billing_webhook_events` keyed by `provider_event_id`) activate plans/add-ons, record `payment_transactions`, and issue invoices.
- **GST Tax & Invoice PDFs (`BILL-010`–`BILL-012`, `TBD-014`):** Adds 18% GST on top of subtotal — split as `9% CGST + 9% SGST` when buyer org state matches supplier state (`Maharashtra` / `MH`) or `18% IGST` otherwise — assigns gap-safe sequential `INV-YYYYMM-NNNNNN` numbers, generates deterministic valid PDF 1.4 documents stored privately via `StoragePort`, and restricts download to authorized `BILLING_MANAGE` callers (`OWNER` & `BILLING_USER` only).
- **Grace Period & Cancellation (`BILL-015`):** Payment failure transitions `ACTIVE -> PAST_DUE` with a 7-day `grace_until` window before restricting new capacity; cancellations preserve current period entitlements until `current_period_end` (`cancel_at_period_end = true`).
- **Backend Quota Enforcement (`EntitlementChecker`):** `MemberAndInvitationService`, `RecordingService`, and `TranscriptionService` invoke lightweight `EntitlementChecker` hooks inside `com.callos.platform.events` so seat limits, storage caps, and monthly transcription allowances cannot be bypassed outside the UI.

### ADR-015: Phase 10 Production Hardening, Retention Governance, Distributed Rate Limiting & DR Runbooks (`NFR-*`, `TBD-017`, `TBD-018`, `TBD-019`)
- **Status:** `Approved (Phase 10 Baseline)`
- **Retention Governance (`TBD-017`, `DATA-009`):** Adds per-organization configurable retention windows (`call_retention_days=1095`, `recording_retention_days=180`, `export_retention_days=7`, `webhook_retention_days=90`, `audit_retention_days=365`) plus durable `retention_purge_runs` (`V10`). Automated/manual sweeps preserve `LEGAL_HOLD` recordings and never delete statutory GST `billing_invoices` (`8`-year tax hold).
- **SMB Load Profile & Query-Plan Indexing (`TBD-018`, `DATA-012`):** Targets `100` active orgs (`~1,500` users, `50,000` calls/day, `~100 RPS` sustained / `250 RPS` peak; API read `P95 <= 500 ms`, Reports `P95 <= 2,000 ms`) backed by `V10` composite indexes, HikariCP pool bounds, gzip HTTP compression, and toggleable PostgreSQL-backed `JdbcDistributedRateLimiter` (`rate_limit_counters`) alongside `InMemoryRateLimiter` behind `RateLimiterPort`.
- **Availability, Security & DR Operations (`TBD-019`, `NFR-SEC-*`, `NFR-OBS-*`):** Locks `99.5%` uptime target, `RPO <= 24h`, and `RTO <= 4h`; adds startup `ProductionReadinessValidator` blocking dev secrets/`*` CORS in staging/production, strict CSP/HTTP security headers (`next.config.ts` & `SecurityConfig`), Micrometer operational metrics, authenticated Owner/Admin diagnostics (`GET /api/v1/ops/diagnostics`), CI Trivy SCA + Gitleaks scanning, and documented threat model & DR runbooks (`docs/operations/`).
