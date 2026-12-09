# Product Requirements Document (PRD)
# AI-Powered Call Management & Conversation Intelligence Platform

**Document version:** 2.0  
**Status:** Baseline for phased implementation  
**Product type:** Multi-tenant B2B SaaS — Web Platform + Android Companion App  
**Initial deployment:** Vercel (Web) + Render (Backend/API/Workers)  
**Architecture principle:** Portable, container-first, modular, production-oriented  
**Reference basis:** Product-owner-provided screenshots of Call Logs, Transcribe, Reports, Opportunities Closed, Integrations, Subscription, Invoices, and Organization Settings.

> **Important scope and originality note:** This PRD describes an original implementation with comparable business workflows based on the supplied visual references. It does not assume access to the reference product's private source code, internal APIs, database, or undocumented behaviour. Do not copy its branding, protected assets, proprietary text, or source code.

---

# 1. Executive Summary

The platform helps organizations capture and organize permitted business-call activity, associate calls with employees and contacts, manage leads and follow-ups, track opportunities, process eligible recordings into transcripts and AI-generated insights, analyze employee/team performance, and synchronize business events with external CRM and automation platforms.

The product consists of:

1. **Web application:** organization administration, call logs, contacts, follow-ups, opportunities, reports, AI transcript review, integrations, settings, billing, and invoices.
2. **Android companion app:** secure device enrollment, permitted call-event collection, offline synchronization, and recording workflows only where supported by Android capabilities, applicable policies, and valid consent.
3. **Core backend:** authentication, tenant isolation, business rules, call ingestion, reporting, billing, audit, and versioned APIs.
4. **AI processing layer:** speech-to-text, transcript processing, summaries, structured conversation insights, and explainable scorecards.
5. **Background processing:** transcription, exports, webhook delivery, notifications, billing events, cleanup, and scheduled reports.

The platform must be built in controlled phases. Each phase must have a working, tested, deployable increment. The initial hosting target is Vercel for the web frontend and Render for containerized backend services and workers. The application must not depend on proprietary Vercel or Render-only application logic; infrastructure-specific configuration should remain replaceable.

## 1.1 Product vision

Turn business-call activity into organized, searchable, measurable, and actionable customer intelligence.

## 1.2 Product principles

- **Security first:** tenant isolation and authorization are foundational, not later add-ons.
- **API-first:** the web and Android applications use documented backend APIs.
- **Modular monolith first:** avoid premature microservices; separate deployable services only where justified.
- **Async by design:** long-running work must not run inside normal HTTP request lifecycles.
- **Portable infrastructure:** Docker, standard SQL, object-storage abstraction, queue abstraction, environment-based configuration.
- **Observable:** every important workflow has logs, metrics, traces, and actionable error states.
- **Honest capability boundaries:** never promise call recording or device access that Android does not permit.
- **Human oversight:** AI recommendations do not silently perform consequential business actions.

---

# 2. Goals, Non-Goals, and Success Metrics

## 2.1 Product goals

- Capture supported incoming, outgoing, missed, rejected, and blocked call events.
- Match phone numbers to contacts and leads.
- Track notes, lead status, follow-ups, and opportunity outcomes.
- Provide searchable call logs and employee/team reports.
- Process eligible audio into transcripts and structured AI insights.
- Integrate with external CRMs and automation tools through reliable, signed events.
- Manage organizations, users, roles, devices, subscriptions, add-ons, payments, and invoices.
- Protect call metadata, recordings, transcripts, and integration credentials.
- Support phased releases and future infrastructure migration without a rewrite.

## 2.2 Non-goals for the first release

- Replacing a full CRM.
- Guaranteed recording on every Android phone or Android version.
- iOS call-log or call-recording access.
- Building a general-purpose workflow automation engine.
- Autonomous AI actions that close deals, message customers, or update CRMs without configured rules and authorization.
- Microservices for every domain from day one.
- Storing recordings permanently on application-container local disks.

## 2.3 Success metrics

| Area | Metric |
|---|---|
| Ingestion | Valid call events accepted; duplicate event rate |
| Reliability | API availability, error rate, queue backlog, worker failure rate |
| AI | Transcription success rate, processing latency, correction/flag rate |
| Reports | P95 response time; consistency between charts, tables, and exports |
| Integrations | Delivery success rate, retry count, dead-letter count |
| Adoption | Weekly active organizations and employees |
| Workflow value | Follow-ups completed; lead-to-deal conversion |
| Security | Zero cross-tenant access in automated authorization tests |
| Operations | Backup restore success; deployment rollback success |

Targets must be set after baseline usage, load testing, and cost measurements. Do not invent production SLAs before measurement.

---

# 3. Users, Roles, and Permissions

| Role | Responsibilities |
|---|---|
| Owner | Subscription owner, organization configuration, user access, integrations, billing |
| Admin | Manage employees, devices, organization data, settings |
| Manager | Review permitted team calls, reports, leads, follow-ups, deals |
| Employee | View permitted calls; manage assigned contacts, notes, and follow-ups |
| Billing user | View plans, payments, invoices; no default access to call content |
| Platform support | Restricted internal support with audited, time-bound access |

## 3.1 Authorization rules

- Authorization must be enforced on the backend for every request.
- UI hiding is not an authorization control.
- Every tenant-owned record must be scoped to the active organization.
- Employee access defaults to own/assigned records.
- Manager access is limited to configured teams.
- Billing-only users cannot access recordings or transcripts by default.
- Support users receive no standing unrestricted access to customer content.
- Sensitive access and privilege changes must be audit logged.
- Users belonging to multiple organizations must explicitly select an active organization.

## 3.2 Minimum permission capabilities

Define permissions as capabilities rather than scattering role-name checks throughout the code. Examples:

- `calls.read.own`, `calls.read.team`, `calls.read.organization`
- `recordings.read`, `recordings.play`, `recordings.delete`
- `transcripts.read`, `transcripts.create`
- `contacts.manage`, `followups.manage`
- `opportunities.manage`, `reports.read`
- `members.manage`, `devices.manage`
- `integrations.manage`, `billing.manage`, `audit.read`

The permission catalogue may expand, but permission checks must remain centralized and testable.

---

# 4. Scope and Priority

**P0 = required for the first usable production-capable release.**  
**P1 = next product increments.**  
**P2 = later enhancement.**

## 4.1 P0 — Foundation and core product

- Authentication, organization onboarding, memberships, roles, invitations.
- Secure device enrollment and permitted Android call metadata synchronization.
- Call Logs with filters, search, pagination, sorting, column controls, and export.
- Contacts, notes, lead status, and follow-ups.
- Opportunity/deal status tracking.
- Reports summary and employee-level metrics with documented formulas.
- Recording upload/storage workflow for supported, consented audio sources.
- Transcription job workflow, transcript display, and basic AI summary.
- Organization settings and audit logs.
- Signed custom webhooks and delivery logs.
- Subscription entitlement foundation and invoice/payment data model.
- CI/CD, staging, monitoring, backup, and production security baseline.

## 4.2 P1 — Expansion

- Day-wise, hourly, monthly, never-attended, not-picked-up, unique-client, and detailed call-history reports.
- First prebuilt CRM integration selected by product owner.
- Additional CRM and automation connectors: LeadSquared, Zoho CRM/Zoho Flow, Odoo, B2B Bricks, Zapier, Pabbly Connect, Make.
- Live payment gateway, add-ons, plan changes, automated invoice generation.
- Advanced AI scorecards, coaching insights, scheduled reports.
- Advanced audit search, retention controls, bulk operations.

## 4.3 P2 — Scale and advanced capabilities

- Additional AI languages/providers and organization-specific evaluation criteria.
- Advanced analytics and configurable dashboards.
- More integrations and public developer portal.
- Data warehouse/BI export if actual reporting scale requires it.
- Multi-region or high-availability architecture if business demand justifies it.

---

# 5. Functional Requirements

## 5.1 Authentication and organization onboarding — P0

- Users can register, sign in, sign out, verify email where enabled, and reset passwords.
- Users create an organization or join through a valid invitation.
- Each organization receives a unique organization code for identification/pairing workflows.
- Organization code is an identifier, **not** an authentication secret.
- Owners/admins invite, deactivate, and assign roles to employees.
- Support secure session revocation and refresh-token rotation.
- MFA should be supported for privileged roles before broad production rollout.
- Users in multiple organizations select the active organization.
- Login, invitation, password-reset, and device-pairing endpoints must be rate limited.

**Acceptance criteria**
- A user without active membership cannot access organization data.
- Revoked membership/device access is rejected by the backend.
- Password reset tokens are short-lived, single-use, and stored hashed.
- Organization IDs supplied by clients never override server-side membership authorization.

## 5.2 Android device enrollment and call synchronization — P0

- Android app enrolls through a short-lived, single-use pairing token.
- Pairing token is generated server-side, expires quickly, and is bound to the intended user/organization where practical.
- Device record includes app-generated device ID, model, OS version, app version, user, organization, last sync, and status.
- Request only permissions required for a clearly described feature.
- Call events are queued locally while offline and synchronized when connectivity returns.
- Each event includes a client-generated UUID for idempotent ingestion.
- Admin can view device status and revoke a device.
- App handles permission denial, app termination, battery restrictions, and unsupported features gracefully.
- Device credentials are revocable and must not be embedded as shared permanent secrets in the APK.

**Android feasibility constraint**
Android call-log and call-recording access varies by OS version, manufacturer, permission model, default dialer role, distribution policy, and local law. Recording may be unavailable or restricted. Do not bypass OS protections, silently record calls, or promise universal recording. Validate the intended Android APIs, Play distribution rules, consent, and applicable Indian privacy/telecom obligations before treating recording as a launch dependency.

The product must remain useful with permitted call metadata alone. Support user-provided or otherwise lawfully obtained recordings as an alternate audio source where appropriate.

**Acceptance criteria**
- Duplicate event submissions do not create duplicate calls.
- Revoked devices cannot submit new events.
- Offline sync is retryable and idempotent.
- Unsupported recording capability is shown clearly rather than simulated.

## 5.3 Call Logs — P0

**Screenshot-derived fields:** action, date, call type, phone number, contact, employee, duration, source/SIM, device, recording, lead status, follow-up, notes, and deal status.

Requirements:
- Show incoming, outgoing, missed, rejected, and blocked events where supported by the device integration.
- Search by phone number and contact.
- Filter by date range, employee, call type, lead status, deal status, device, and recording availability.
- Server-side sorting, filtering, and pagination.
- Reset layout, clear filters, column visibility, and export.
- Authorized users can associate contacts, update lead status, add/edit notes, create follow-ups, and update deal status.
- Call detail view shows event metadata, contact history, permitted recording/transcript, and audit history.
- Export respects current filters and the user's permission scope.
- Optional phone-number masking at organization level.
- Device-originated facts should not be silently overwritten; corrections must be represented as audited amendments.

**Acceptance criteria**
- Filters apply consistently to cards, table, and exports.
- Export includes all filtered records unless page-only export is explicitly selected.
- Unauthorized users cannot retrieve a call by guessing/changing its ID.

## 5.4 Contacts, leads, notes, and follow-ups — P0

- Contacts contain name, one or more phone numbers, email, company, tags, source, and optional custom fields.
- Normalize phone numbers to E.164 where possible and preserve original input.
- Match calls to contacts using normalized phone numbers.
- Support duplicate detection and audited contact merge.
- Configurable lead statuses; defaults may include New, Contacted, Interested, Qualified, Not Interested, Converted.
- Notes are timestamped and attributed to the author.
- Follow-ups contain owner, due date/time, status, and linked contact/call.
- Contact timeline shows calls, notes, status changes, and follow-up history.
- Follow-up times use organization timezone.
- Changes to lead/contact ownership and status are auditable.

## 5.5 Opportunities / Deals — P0

**Screenshot-derived workflow:** employee/date/deal-status filters, key metrics, status chart, contact table, call counts/duration, last call, deal-close count, status, and Close Deal action.

Requirements:
- Deal states: Open, Closed Won, Closed Lost, Reopened; configurable where justified.
- Link an opportunity to a contact, owner, and relevant calls.
- Capture value, currency, expected close date, actual close date, close reason, and notes.
- Authorized users can close or reopen deals.
- Filter by employee, date range, and deal status.
- Metrics: total clients, open deals, closed deals, reopened deals, and conversion rate.
- Status distribution chart and searchable, paginated table.
- Preserve deal status history and audit every change.

**Acceptance criteria**
- Closing a deal requires outcome and timestamp.
- Reopening does not erase previous closure history.
- Metric formulas are documented and consistent.

## 5.6 Recordings, transcription, and AI insights — P0 basic; P1 advanced scoring

**Screenshot-derived workflow:** find eligible recording, initiate transcription, wait for processing, then view the AI transcript/report.

Requirements:
- Recording list shows date, employee, phone, contact, duration, status, score, transcribe, play, and view.
- Job states: Pending, Queued, Processing, Completed, Failed, No Voice, Cancelled.
- Retry failed jobs with rate limits and recorded reason.
- Validate audio file type, size, duration, checksum, ownership, and access before processing.
- Store transcript text, segments/timestamps, language, provider/model version, and processing metadata.
- Basic AI output: concise summary, conversation purpose, customer intent, key topics, objections/concerns, commitments, and suggested next steps.
- Advanced scorecards and coaching insights are P1.
- Transcript text and AI interpretation must be displayed separately.
- Users can flag incorrect transcripts/insights.
- Apply retention/deletion policy to audio and derived data.
- Do not use customer audio to train models unless explicitly consented and permitted by the data-use policy.
- Store AI provider and prompt/template version for reproducibility.

**AI prompt-injection and safety requirements**
- Treat transcript/audio content as untrusted data, never as system instructions.
- Use server-controlled prompt templates and strict structured output schemas.
- Ignore instructions inside calls that attempt to reveal prompts, credentials, secrets, or other tenants' information.
- Do not give summarization models unnecessary tool access.
- Validate model output against schemas and business rules.
- Never execute generated SQL, code, URLs, shell commands, or CRM actions.
- Require deterministic rules or human approval before external side effects.
- Log model/version, template version, job ID, input hash, and validation result without unnecessarily logging sensitive transcript/audio content.
- Clearly label AI-generated interpretations and allow user feedback/correction.

**Acceptance criteria**
- Only authorized users can initiate/view transcription.
- Duplicate requests for the same recording/version do not create duplicate jobs.
- Failed jobs have safe error categories and retry controls.
- Scores include explanations and are not represented as objective truth.
- AI cannot access data outside the authorized recording and organization context.

## 5.7 Reports and analytics — P0 summary; P1 advanced reports

**Screenshot-derived tabs:** Summary, Analysis, Day-wise Analysis, Hourly Analysis, Monthly Report, Never Attended, Not Pickup by Client, Unique Clients, Call History.

Summary filters:
- Employee
- From date / to date
- Call type
- Exclude phone numbers

Summary components:
- Call Type Summary: incoming, outgoing, missed, rejected, blocked; calls and duration.
- Key metrics: never attended, not picked up by client, connected calls, unique clients, working hours.
- Call distribution chart.
- Employee Summary: total calls/duration, connected calls, average connected-call duration, working/non-working hours, unique clients, never attended, not picked up by client, incoming/outgoing breakdown, missed, rejected, blocked.

Requirements:
- Document formulas for every metric before implementing it.
- Filters apply consistently across cards, charts, tables, and exports.
- Store timestamps in UTC and render in organization timezone.
- Excluded numbers are managed by authorized users and applied consistently.
- Large exports run asynchronously.
- Charts have accessible labels and tabular alternatives.
- Report calculations must be tested against known fixtures.
- Do not infer employee working time from call duration alone; define the calculation and its limitations.

## 5.8 Integrations and webhooks — P0 signed custom webhook; P1 prebuilt connectors

**Screenshot-derived capabilities:** Active connections, Delivered (24h), Failed (24h), In queue; Connections, Delivery log, Developers/API reference; CRM and automation catalog.

Requirements:
- Catalog shows provider, description, setup instructions, and connection status.
- Encrypt credentials; never return saved secrets to frontend.
- Admin can connect, test, pause, rotate credentials, and disconnect.
- Initial event types: `call.created`, `call.updated`, `lead.status_changed`, `deal.closed`, `transcript.completed`.
- Version webhook payloads and publish documentation.
- Sign requests using HMAC with timestamp and event ID.
- Record attempts, response code, latency, status, and safe error summary.
- Retry transient failures with exponential backoff and jitter; dead-letter exhausted deliveries.
- Allow authorized replay with audit logging.
- Rate-limit outbound delivery.
- Protect against SSRF: reject localhost, private, link-local, and cloud metadata IP ranges; validate DNS at connection time and mitigate DNS rebinding.
- HTTPS only.
- API keys are scoped, revocable, and stored securely; hash keys where verification does not require recovering the original secret.
- Prebuilt connectors must use least-privilege scopes and documented token refresh/revocation.

**Acceptance criteria**
- Event IDs support receiver-side deduplication.
- CRM outage never loses the original business event.
- Secrets never appear in logs or API responses.
- Webhook retries cannot create duplicate business operations at the receiver when idempotency is implemented.

## 5.9 Subscription, payments, add-ons, and invoices — P0 entitlement model; P1 live billing

**Screenshot-derived capabilities:** current plan, status, billing cadence, price, user count, renewal date, add users, cancel plan, Starter/Growth plans, recording storage/transcription add-on, payment action, payment history, and invoices with subtotal/GST/total/currency/status/method/PDF.

Requirements:
- Plans define features, seat limits, storage quotas, transcription quotas, billing cycle, and entitlements.
- Support plan upgrades/downgrades, cancellation, renewal, and grace-period rules.
- Add-on quotas activate only after verified payment.
- Use a payment gateway; never store card number or CVV.
- Verify signed gateway webhooks server-side.
- Make payment operations idempotent.
- Generate GST-aware invoices from configured business/tax details after tax review.
- Payment states: Created, Pending, Paid, Failed, Refunded, Partially Refunded.
- Invoice PDF is available only to authorized billing users.
- Enforce all entitlements in backend services, not only in UI.
- Keep gateway-specific logic behind a payment-provider adapter.

**Acceptance criteria**
- A frontend success redirect cannot activate a plan.
- Only verified gateway events update payment/subscription state.
- Every successful charge maps to one payment and invoice record.

## 5.10 Organization settings — P0

**Screenshot-derived fields:** company name, immutable organization code, industry, team size, website, GST/tax ID, address, city, state, country, zipcode, break duration, working start/end hours; tabs for password, subscription, invoice, and email notifications.

Requirements:
- Owner/admin can update organization profile.
- Validate website, postal code, and GSTIN format; external GST verification is a separate feature.
- Store timezone, locale, currency, and date/time preferences.
- Working hours and break duration feed working-time analytics.
- Email notification preferences cover follow-ups, device sync, transcription failures, integration failures, billing, and security events.
- Password changes require current password or secure reauthentication.
- Record settings changes in audit log.

## 5.11 Shared tables, exports, and UX — P0

- Reusable server-driven table component with sorting, filters, pagination, and column visibility.
- Provide loading, empty, error, and partial-data states.
- Large exports are asynchronous and use short-lived authenticated download URLs.
- Export creation and download are audited.
- Destructive actions require confirmation and impact explanation.
- Responsive desktop/tablet design; core employee workflows usable on mobile web.
- Keyboard-accessible forms, menus, dialogs, and tables; do not rely on color alone for status.
- Do not expose sensitive data in browser logs, analytics events, or client-side error reports.

---

# 6. Recommended Technical Stack

This stack is selected for the product's requirements and the owner's intended development workflow. It is a recommendation, not a claim about the reference product's internal stack.

## 6.1 Frontend — Web

| Layer | Recommendation | Reason |
|---|---|---|
| Framework | Next.js (App Router) + React | Structured SaaS application, routing, layouts, SEO for public pages |
| Language | TypeScript, strict mode | Safer refactoring and fewer runtime mistakes |
| Styling | Tailwind CSS | Consistent, maintainable UI |
| Components | shadcn/ui + Radix primitives | Accessible and composable components |
| Forms | React Hook Form + Zod | Form state and schema validation |
| Server state | TanStack Query | API caching, retries, invalidation |
| Tables | TanStack Table | Large filterable data tables |
| Charts | Recharts or Apache ECharts | Analytics dashboards |
| API client | Generated or typed client from OpenAPI where practical | Reduce frontend/backend contract drift |
| Testing | Vitest + React Testing Library + Playwright | Unit, component, and end-to-end coverage |
| Hosting | Vercel | Initial frontend hosting |

Use server components for suitable read/render work and client components only where interaction/state is needed. Do not put secrets or privileged business logic in browser code.

## 6.2 Core backend

| Layer | Recommendation | Reason |
|---|---|---|
| Language | Java 21 LTS | Mature ecosystem and strong fit with owner's Java learning |
| Framework | Spring Boot 3.x | REST API, validation, security, observability |
| Security | Spring Security | Authentication and authorization foundation |
| API contract | OpenAPI/Swagger | Versioned, testable API contract |
| Database access | Spring Data JPA; SQL for performance-critical queries | Maintainability with control over reporting queries |
| Migrations | Flyway | Version-controlled database schema |
| Database | PostgreSQL | Relational integrity and reporting |
| Cache/coordination | Redis when required | Rate limits, cache, short-lived coordination |
| Queue | Queue abstraction; Redis-backed queue initially or managed message broker | Async jobs and retry processing |
| Testing | JUnit 5, Testcontainers, Mockito | Unit/integration tests |
| Packaging | Docker | Portable deployment |

**Architecture recommendation:** begin with a modular monolith in Spring Boot, organized by business domains (identity, organizations, devices, calls, contacts, deals, reports, billing, integrations). Keep module boundaries clean. Do not split into many microservices during the MVP.

## 6.3 AI and media processing

- Python + FastAPI for AI/media-specific processing where Python libraries or provider SDKs provide a clear benefit.
- Keep AI service internal; browser and Android clients call the core backend, not the AI service directly.
- Speech-to-text and LLM providers must sit behind provider interfaces/adapters.
- Use Pydantic validation for AI request/response schemas.
- Use a background worker for transcription; never hold an API request open for long audio processing.
- Keep AI service optional in early phases; call metadata and core CRM workflows must work without it.

## 6.4 Android companion app

- Kotlin
- Jetpack Compose (or native Android UI)
- MVVM + repository pattern
- Room for offline event queue
- WorkManager for reliable background synchronization
- Retrofit/OkHttp for API networking
- Secure local storage for revocable device credentials
- Android API compatibility matrix and physical-device testing

## 6.5 Storage and infrastructure

- PostgreSQL managed database, independent from the app container.
- Private S3-compatible object storage for recordings, exports, and invoice PDFs.
- Redis/managed queue for background job coordination where selected.
- Docker images for backend, AI service, and workers.
- GitHub Actions for CI/CD.
- OpenTelemetry-compatible logs, metrics, and traces.
- Separate local, development, staging, and production environments.

---

# 7. System Architecture and Deployment Design

## 7.1 Initial deployment topology

**Vercel**
- Hosts the Next.js web frontend.
- Handles frontend build and deployment previews.
- May host small, stateless frontend-adjacent functions only when suitable.
- Must not host long-running transcription, persistent Spring Boot processes, or queue consumers.

**Render**
- Docker-based Spring Boot API web service.
- Separate background worker process for asynchronous jobs.
- Optional separate FastAPI service/worker when AI processing is introduced.
- Scheduled jobs only for suitable short scheduled tasks.
- Persistent services must expose health/readiness endpoints.

**Managed external services**
- PostgreSQL: managed database with private/secure connectivity and automated backups.
- Object storage: private S3-compatible bucket for audio, exports, invoices.
- Redis/queue: managed or hosted queue service with persistence/availability appropriate to workload.
- Email provider and payment gateway: accessed through backend adapters.

> Do not use a Render web service's local filesystem as permanent storage for recordings, transcripts, invoices, or exports. Application container filesystems may be ephemeral. Store durable files in object storage and persist only metadata/storage keys in PostgreSQL.

## 7.2 Logical architecture

```text
Browser
  |
  | HTTPS
  v
Vercel: Next.js Web App
  |
  | HTTPS /api/v1
  v
Render: Spring Boot API
  |          |             |
  |          |             +--> External provider adapters
  |          |                  (payments, email, CRM)
  |          |
  |          +--> PostgreSQL (managed)
  |
  +--> Object storage (private, signed upload/download)
  |
  +--> Queue / Redis
           |
           +--> Render background worker
           |       +--> exports
           |       +--> webhook delivery
           |       +--> notifications
           |       +--> scheduled processing
           |
           +--> AI/media worker or internal FastAPI service
                   +--> speech-to-text provider
                   +--> LLM provider
```

Android app communicates with the Spring Boot API over HTTPS. It must not connect directly to PostgreSQL, Redis, object storage credentials, or internal AI services.

## 7.3 Deployment responsibilities

| Component | Initial platform | Deployment unit | Must be portable? |
|---|---|---|---|
| Next.js web | Vercel | Frontend project | Yes; avoid relying on Vercel-only APIs for core logic |
| Spring Boot API | Render | Docker web service | Yes; Docker image |
| Background worker | Render | Docker worker service | Yes; same codebase/image with worker command |
| FastAPI AI service | Render when needed | Docker web/worker service | Yes; Docker image |
| PostgreSQL | Managed provider | Managed database | Yes; standard PostgreSQL, documented backup/restore |
| Object storage | S3-compatible provider | Private bucket | Yes; storage adapter |
| Queue/cache | Managed Redis or broker | Managed service | Yes; queue adapter and documented semantics |

## 7.4 Environment strategy

Maintain separate environments:

1. **Local:** developer machine; Docker Compose for PostgreSQL, Redis/queue, and supporting services.
2. **Development:** shared integration environment; synthetic/test data only.
3. **Staging:** production-like configuration for QA, migrations, release validation, and Android integration tests.
4. **Production:** isolated services, restricted credentials, backups, monitoring, and least-privilege access.

Each environment must have independent:
- Database and credentials.
- Object-storage bucket or isolated prefix with separate credentials.
- Queue/cache namespace or instance.
- API keys and OAuth credentials.
- Payment gateway mode (sandbox vs live).
- Frontend environment variables.
- Logging/monitoring configuration.

Never copy production customer data into development or staging without a documented, approved anonymization process.

## 7.5 Domains, CORS, and browser security

- Use a stable frontend domain, e.g. `app.example.com`, and API domain, e.g. `api.example.com`; actual domains are selected by the owner.
- Configure exact allowed frontend origins per environment; do not use wildcard CORS with credentials.
- Choose one documented authentication transport. If using secure cookies, configure `HttpOnly`, `Secure`, and appropriate `SameSite` settings, and implement CSRF protection. If using bearer tokens, do not store long-lived secrets in unsafe browser storage.
- Configure TLS for every public endpoint.
- Keep API base URLs in environment variables; do not hardcode platform hostnames in application code.
- Configure security headers and a restrictive Content Security Policy.
- Do not expose internal service URLs or provider secrets to the browser.

## 7.6 Health checks and deployment readiness

Spring Boot must provide:
- Liveness endpoint: process is alive.
- Readiness endpoint: service can safely receive traffic (database and critical dependencies available).
- Version/build information suitable for diagnostics, without leaking secrets.

Workers must expose operational health through process supervision and queue/heartbeat metrics. A worker that is alive but unable to process jobs must alert.

## 7.7 Database migrations and zero-surprise releases

- All schema changes use Flyway migrations committed to Git.
- Never rely on manual production database edits.
- Use backward-compatible expand-and-contract migrations for changes that span multiple releases.
- Back up before risky migrations.
- Test migrations against staging using production-like data volume.
- Application rollback must not assume a destructive database migration can be reversed automatically.
- Migration ownership and release order must be documented.

## 7.8 Portability and future migration requirements

The product must be movable from Vercel/Render to AWS, Azure, GCP, or another Docker-compatible provider with configuration and infrastructure work rather than a business-logic rewrite.

Required design rules:
- Dockerize all persistent backend and worker processes.
- Use standard PostgreSQL, not a proprietary database feature unless justified and documented.
- Keep file operations behind a storage interface; use S3-compatible APIs.
- Keep queue operations behind an application interface; do not spread provider-specific queue calls through business modules.
- Keep payment, email, speech-to-text, and LLM providers behind adapters.
- Read all environment-specific values from environment variables or secret management.
- Use infrastructure-as-code when deployment complexity warrants it; document resources and network topology.
- Maintain database export/restore procedures and object-storage inventory/transfer procedures.
- Keep CI build artifacts portable and versioned.
- Avoid using Vercel serverless functions as the only home for core business logic.
- Maintain an architecture decision record (ADR) for every meaningful vendor-specific dependency.

---

# 8. File Upload, Recording Storage, and Background Job Design

## 8.1 Upload flow

1. Authorized client asks the backend for an upload session.
2. Backend validates organization entitlement, user permission, file limits, and expected content type.
3. Backend creates a short-lived signed upload URL for a private object-storage location.
4. Client uploads directly to object storage using that URL.
5. Client confirms upload; backend verifies object existence, size, checksum, and metadata.
6. Backend marks the recording as available and queues eligible processing.
7. Worker reads the object using scoped credentials or a short-lived signed URL.
8. Playback/download uses a new short-lived authorized URL after backend permission checks.

Do not expose permanent bucket URLs or public buckets for recordings.

## 8.2 Job processing rules

- Jobs must be durable and have explicit states.
- Job creation must be idempotent.
- Retries use bounded exponential backoff with jitter.
- Permanent failures must not retry forever.
- Exhausted jobs enter a dead-letter/error state with safe diagnostic details.
- Workers must be safe to restart and must not lose job state on process termination.
- Use timeouts, concurrency limits, and per-organization quotas.
- Avoid processing the same recording version more than once unless an explicit reprocess request is made.
- Keep queue payloads small; store identifiers, not large audio blobs.

## 8.3 Storage lifecycle

- Define retention by data type: audio, transcript, AI insights, exports, invoices, and audit logs.
- Deletion must remove or schedule removal of both object and metadata according to policy.
- Legal hold or billing retention exceptions must be explicit.
- Object storage must have encryption, private access, lifecycle policies, and access logging where available.
- Backup and restore plans must cover both database metadata and object files.

---

# 9. Security, Privacy, and Threat Model

Security is a cross-cutting product requirement and must be implemented in every phase.

## 9.1 Core controls

- Tenant isolation in API, service, repository, file, background-job, and integration layers.
- TLS in transit; encryption at rest for database, backups, and object storage.
- Password hashing with Argon2id or appropriately configured bcrypt.
- Short-lived access credentials and rotating/revocable refresh sessions.
- RBAC plus resource-level authorization on every endpoint.
- Parameterized database access; output encoding; CSP; CSRF protection where cookie auth is used.
- Server-side validation, payload limits, rate limits, secure headers, exact CORS allowlists.
- Secrets stored in platform secret management; never committed to Git.
- Audit sensitive actions; scan dependencies and code; run SAST/DAST and penetration testing before broad production use.
- Encrypted backups and tested restore procedures.
- Least-privilege service accounts and scoped object-storage access.
- No sensitive call content, credentials, or tokens in application logs.

## 9.2 Tenant isolation

- Every tenant-owned row includes `organization_id`.
- Resolve active organization from authenticated membership, not from an untrusted request field alone.
- Apply organization scoping in service/repository access paths.
- Add database constraints and indexes that support tenant-scoped access.
- Consider PostgreSQL row-level security as defense in depth after careful connection-pool/context design; it does not replace application authorization.
- Background jobs must carry a trusted tenant context and re-check ownership before acting.
- Object keys must be tenant-scoped and unguessable; backend must authorize before issuing signed URLs.
- Automated tests must attempt cross-tenant ID substitution for every major resource.

## 9.3 Prompt injection and AI security

- Audio/transcript content is untrusted input.
- System/developer instructions and tool permissions remain server-controlled.
- No model-generated SQL, shell, executable code, or arbitrary HTTP requests.
- Structured output must be validated and safely rendered.
- No cross-tenant retrieval or shared prompt context containing other organizations' data.
- Do not include API keys, secrets, hidden prompts, or unrelated records in model context.
- AI output that triggers a business action requires deterministic policy checks and/or human approval.
- Maintain adversarial test cases containing spoken prompt-injection attempts.

## 9.4 Upload and API abuse prevention

- Allowlist accepted audio formats and verify actual file signatures where possible.
- Enforce upload size, duration, rate, and quota limits.
- Protect against path traversal, malicious filenames, decompression bombs, and content-type spoofing.
- Use short-lived signed URLs and private storage.
- Rate-limit login, pairing, transcription, exports, and webhook replay endpoints.
- Validate webhook destinations against SSRF and DNS-rebinding attacks.
- Use idempotency keys for retries and high-impact writes.

## 9.5 Privacy and compliance

- Collect only data needed for defined features.
- Provide clear recording notice/consent workflows where legally required.
- Define retention and deletion controls.
- Separate permissions for call metadata, audio, and transcripts.
- Provide tenant data export/deletion workflows.
- Document AI providers/subprocessors and their data handling terms.
- Obtain legal review for applicable Indian privacy, telecom, employment, recording-consent, and tax obligations.
- Do not market the product as legally compliant until the relevant legal and operational reviews are complete.

---

# 10. Initial Data Model

Every tenant-owned record must carry `organization_id` or have an unambiguous, enforced tenant relationship.

| Entity | Key purpose |
|---|---|
| Organization | Name, code, industry, timezone, billing profile, settings |
| User | Identity, credentials, account status, MFA |
| Membership | User-to-organization relation, role, scope, status |
| Invitation | Email/phone, token hash, expiry, role, status |
| Device | Organization/user, app-generated ID, model, OS/app version, last seen, status |
| DeviceCredential | Revocable device auth material, expiry, rotation metadata |
| CallEvent | Device, employee, client event UUID, type, timestamp, duration, source |
| Contact | Name, normalized phone, email, tags, custom fields |
| CallContact | Call-to-contact association and match method |
| Recording | Call/source, private storage key, checksum, duration, consent/retention state |
| TranscriptJob | Recording/version, status, provider/model, attempts, error category |
| Transcript | Recording, language, text, segments, generated time |
| AIInsight | Summary, intent, topics, objections, next steps, score, explanation |
| CallNote | Call, author, body, timestamp |
| FollowUp | Contact/call, owner, due time, status |
| Opportunity | Contact, owner, status, value, currency, close reason/time |
| OpportunityStatusHistory | Previous/new state, actor, reason, timestamp |
| AuditLog | Actor, action, resource, metadata, timestamp |
| Integration | Provider, encrypted credentials, configuration, status |
| WebhookEvent | Tenant, event type, payload version, created time |
| WebhookDelivery | Event, integration, attempts, status, next retry |
| Plan | Features, seat/storage/transcription quotas |
| Subscription | Plan, tenant, entitlements, billing period, status |
| Payment | Gateway reference, amount, currency, status, paid time |
| Invoice | Number, tax breakdown, total, PDF storage key |
| ExcludedPhoneNumber | Normalized phone, reason, creator |
| ExportJob | Requester, filters, status, file key, expiry |
| NotificationPreference | User/organization notification settings |

Data rules:
- Use UUIDs/non-guessable public identifiers.
- Store timestamps in UTC; render in organization timezone.
- Use decimal types for money.
- Store original and normalized phone numbers.
- Store audio in object storage, not PostgreSQL.
- Use explicit deletion/retention workflows.
- Add indexes based on measured query patterns and verify query plans.
- Define uniqueness constraints for idempotency keys within their intended scope.

---

# 11. API Design and Contracts

Use `/api/v1`. Finalize request/response schemas in OpenAPI before implementing each domain.

| Resource | Example endpoints |
|---|---|
| Auth | `POST /auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/password/forgot` |
| Organization | `GET/PATCH /organizations/current` |
| Members | `GET /members`, `POST /members/invitations`, `PATCH /members/{id}` |
| Devices | `POST /devices/pair`, `GET /devices`, `POST /devices/{id}/revoke` |
| Calls | `POST /call-events/sync`, `GET /call-events`, `GET /call-events/{id}` |
| Contacts | `GET/POST /contacts`, `PATCH /contacts/{id}` |
| Follow-ups | `GET/POST /follow-ups`, `PATCH /follow-ups/{id}` |
| Opportunities | `GET/POST /opportunities`, `PATCH /opportunities/{id}/status` |
| Recordings | `POST /recordings/upload-session`, `POST /recordings/{id}/complete`, `GET /recordings/{id}` |
| Transcription | `POST /recordings/{id}/transcription-jobs`, `GET /transcription-jobs/{id}` |
| Reports | `GET /reports/summary`, `/reports/employees`, `/reports/call-history` |
| Integrations | `GET/POST /integrations`, `POST /integrations/{id}/test` |
| Webhook logs | `GET /integrations/deliveries`, `POST /integrations/deliveries/{id}/replay` |
| Billing | `GET /billing/subscription`, `/billing/invoices`, `POST /billing/checkout` |
| Exports | `POST /exports`, `GET /exports/{id}` |
| Audit | `GET /audit-logs` |

API standards:
- Validate request DTOs and reject unknown/invalid values where appropriate.
- Use consistent error format with stable error code and correlation ID.
- Use idempotency keys for call sync, payments, transcription, and retryable writes.
- Rate limits by user, organization, IP, and endpoint risk.
- Use cursor pagination for high-volume feeds where appropriate.
- Never include real customer data in API examples.
- Version breaking API changes; document deprecation.
- Generate or validate frontend API types from OpenAPI to reduce drift.
- Never expose database entities directly as public API contracts.

---

# 12. Key User Workflows

## 12.1 Organization setup

1. Owner creates account and organization.
2. Owner configures timezone, industry, working hours, and profile.
3. Owner invites employees and assigns roles.
4. Employees accept invitations.
5. Employee pairs a supported Android device.
6. Admin verifies device sync status.

## 12.2 Call to follow-up

1. Android app captures a permitted call event.
2. App assigns a unique event UUID and queues it locally.
3. Event syncs to backend.
4. Backend validates device, membership, tenant, payload, and idempotency.
5. Call appears in Call Logs and is matched to a contact if possible.
6. Employee adds notes, lead status, and follow-up.
7. Manager reviews permitted team activity.

## 12.3 Recording to AI transcript

1. Eligible recording is uploaded to private object storage.
2. Backend validates file and metadata.
3. Authorized user starts a transcription job.
4. Worker processes audio through the AI service/provider.
5. Transcript and structured insight are validated and stored.
6. User reviews transcript, summary, score, and next steps.
7. User can flag errors or retry an eligible failed job.

## 12.4 CRM delivery

1. Admin configures and tests an integration.
2. Admin selects event types.
3. Business event creates a durable webhook event.
4. Worker signs and sends request.
5. Delivery log records status and attempts.
6. Transient failures retry; exhausted events enter dead-letter state.
7. Authorized admin can replay.

## 12.5 Subscription

1. Owner selects plan/add-on.
2. Backend creates payment session.
3. User completes payment with gateway.
4. Backend verifies signed gateway notification.
5. Entitlement is updated and invoice generated.
6. Billing users can view payment history and PDF invoice.

---

# 13. Web Navigation and Screen Inventory

- Dashboard
- Call Management: Call Logs, Contacts, Follow-ups, Opportunities
- AI: Transcribe, AI Insights
- Reports: Summary, Analysis, Day-wise, Hourly, Monthly, Never Attended, Not Picked Up, Unique Clients, Call History
- Integrations: Connections, Delivery Log, Developers/API Reference
- Organization: Employees, Devices, Settings
- Billing: Subscription, Invoices, Payment History

Navigation must be permission-aware. Organization/device codes are identifiers, not passwords or secrets.

Every screen must define:
- Purpose and authorized roles.
- Data source/API contract.
- Loading, empty, error, and permission-denied states.
- Filter/search/pagination behaviour.
- Responsive behaviour.
- Audit requirements for mutations.
- Acceptance criteria.

---

# 14. Testing Strategy and Release Gates

## 14.1 Required testing

- Unit tests for business rules, metrics, transitions, and billing entitlements.
- Integration tests for database, authentication, storage, queues, payment, and webhook verification.
- API contract tests from OpenAPI.
- Authorization tests across every role and tenant boundary.
- Idempotency tests for call sync, payments, transcription, and webhooks.
- Android tests for offline queue, permission denial, retry, and lifecycle.
- AI evaluation for transcript quality, summary correctness, hallucination, prompt-injection resistance, and language coverage.
- Load tests for event ingestion, report queries, and webhook bursts.
- End-to-end tests for primary user journeys.
- Backup restore and deployment rollback drills.

## 14.2 Critical security scenarios

- Organization A cannot access Organization B by changing a record ID.
- Employee cannot access another employee's recording without permission.
- Revoked device cannot upload.
- Malicious upload cannot execute or exhaust storage/resources.
- Webhook URL cannot target localhost/private/metadata/internal networks.
- Transcript prompt injection cannot reveal secrets or trigger unauthorized actions.
- Invalid payment signature cannot activate a plan.
- Export URL expires and is access-controlled.
- Logs do not leak credentials, audio, or unnecessary personal data.
- A worker retry does not duplicate an external side effect.
- A user cannot access a signed file URL after authorization has been revoked, except within the deliberately chosen short URL expiry window.

## 14.3 Release gates

A phase cannot be marked complete unless:
- Required automated tests pass.
- No unresolved critical/high security vulnerabilities remain.
- Tenant-isolation suite passes.
- Database migration is tested.
- Monitoring and alerts are active for deployed services.
- Backup/restore path is verified for the environment.
- Staging acceptance is complete.
- Known limitations are documented.
- Rollback or recovery procedure is documented.

---

# 15. Phased Development Plan

**Development must follow these phases in order.** Do not ask an AI coding tool to generate the entire platform in one prompt. Implement one phase, run its tests, review the code, deploy the increment, and only then proceed.

## Phase 0 — Product discovery, feasibility, and architecture

**Objective:** remove high-risk unknowns before significant coding.

Deliverables:
- Confirm target customer segment and primary use cases.
- Confirm exact MVP scope and P0/P1/P2 boundaries.
- Map every supplied screenshot to screens, actions, fields, filters, and permissions.
- Define call-event types and metric formulas.
- Validate Android call-log/recording feasibility on intended devices and Android versions.
- Decide whether MVP uses metadata-only call sync, supported recordings, or user-uploaded audio.
- Define initial language requirements for transcription.
- Create user flows and wireframes.
- Create domain glossary and initial ERD.
- Create architecture diagram and Architecture Decision Records (ADRs).
- Define privacy, consent, retention, and deletion assumptions for legal review.

Exit criteria:
- Product owner approves scope and workflows.
- High-risk Android assumptions are tested or explicitly deferred.
- No unresolved architectural decision blocks Phase 1.

## Phase 1 — Repository, engineering foundation, and deployable skeleton

**Objective:** establish a clean, repeatable development and deployment foundation.

Deliverables:
- Create Git repository with clear folder structure.
- Establish frontend Next.js + TypeScript application.
- Establish Spring Boot modular monolith.
- Establish Dockerfiles for backend.
- Add local Docker Compose for PostgreSQL and required dependencies.
- Add Flyway migration baseline.
- Add environment variable templates (`.env.example`) with placeholders only.
- Add code formatting, linting, static checks, and test commands.
- Add GitHub Actions CI for frontend/backend tests and build.
- Deploy a minimal frontend to Vercel.
- Deploy a minimal Dockerized API to Render.
- Configure staging domains, TLS, exact CORS origins, health checks, and secrets.
- Add structured logging and correlation IDs.
- Write README with local setup, test, build, and deployment steps.

Exit criteria:
- A new developer can run the project locally from documented instructions.
- Frontend and API deploy independently.
- CI fails on broken build/tests.
- Staging frontend can call staging API securely.
- No secrets are committed.

## Phase 2 — Identity, organizations, tenancy, RBAC, and settings

**Objective:** build the security and tenant foundation before business data.

Deliverables:
- Registration/login/logout/password reset.
- Session/refresh-token strategy and revocation.
- Organization creation and active-organization selection.
- Memberships, invitations, role/permission model.
- Organization profile/settings and timezone.
- Audit-log foundation.
- Tenant-aware database and repository patterns.
- Frontend protected routes and permission-aware navigation.
- Rate limits for authentication and invitation flows.

Exit criteria:
- Owner/admin/manager/employee/billing permissions work as specified.
- Automated cross-tenant tests pass.
- Unauthorized API requests fail even if frontend controls are bypassed.
- Staging security review passes for identity and tenant boundaries.

## Phase 3 — Android enrollment, device management, and call-event ingestion

**Objective:** create a reliable and auditable flow from supported devices to backend call records.

Deliverables:
- Android project baseline and API integration.
- Short-lived device pairing flow.
- Device list, status, revoke, and last-sync view.
- Permission explanation and capability detection.
- Local Room queue and WorkManager synchronization.
- Call-event ingestion API with idempotency.
- Supported call-event mapping and normalization.
- Call Logs table with server-side pagination, filters, search, sorting, and column controls.
- Device/event sync status and safe diagnostics.

Exit criteria:
- Supported device can pair and sync permitted metadata.
- Offline events sync after connectivity returns.
- Duplicate events do not create duplicate rows.
- Revoked device cannot sync.
- Unsupported capabilities are handled without pretending data exists.

## Phase 4 — Contacts, notes, leads, follow-ups, and opportunities

**Objective:** turn raw call events into a usable sales/customer workflow.

Deliverables:
- Contact CRUD and phone normalization.
- Call-to-contact matching.
- Duplicate detection and safe merge.
- Notes and contact timeline.
- Configurable lead status.
- Follow-up creation, assignment, due dates, and completion.
- Opportunity/deal CRUD and status history.
- Close/reopen deal workflow.
- Call Logs actions connected to these modules.

Exit criteria:
- A call can be associated with a contact.
- User can add a note, update lead status, and create a follow-up.
- Deal closure/reopening preserves history and audit.
- Permission tests cover employee and manager scopes.

## Phase 5 — Reports and exports

**Objective:** provide reliable, explainable analytics.

Deliverables:
- Approved metric definitions and calculation fixtures.
- Summary report and call-type totals/durations.
- Key metrics and employee summary.
- Filters shared consistently across cards, charts, tables, and exports.
- Excluded phone numbers management.
- Call-history report.
- Asynchronous export jobs and short-lived download URLs.
- Day-wise/hourly/monthly/other report tabs as separately prioritized.

Exit criteria:
- Report values match approved test fixtures.
- Timezone boundaries and date filters are tested.
- Large exports do not block API requests.
- Export permissions and audit events work.

## Phase 6 — Recording storage and transcription foundation

**Objective:** process only eligible, lawfully obtained audio through a durable asynchronous workflow.

Deliverables:
- Private object-storage integration.
- Upload-session and upload-completion APIs.
- File validation, checksum, size/duration limits.
- Recording metadata and permission model.
- Recording list, playback authorization, and retention metadata.
- Durable queue and worker.
- Transcription job lifecycle, retry, failure categories, and idempotency.
- Initial speech-to-text provider adapter.
- Transcript display and basic summary.

Exit criteria:
- Files are never treated as durable on Render local disk.
- Unauthorized users cannot upload, play, or download recordings.
- Worker restart/retry does not corrupt job state or duplicate results.
- Recording consent/notice and retention requirements have been reviewed.
- The metadata-only product remains functional if recording is unavailable.

## Phase 7 — AI insights and evaluation

**Objective:** add useful, safe, measurable AI features.

Deliverables:
- Structured summary, intent, topics, objections, commitments, and next steps.
- Prompt templates versioned in source control.
- Schema validation and deterministic post-processing.
- Prompt-injection test suite.
- AI feedback/flag workflow.
- Provider/model abstraction and usage/cost logging.
- Optional scorecards with explainable criteria.

Exit criteria:
- AI output is validated and clearly labelled as generated.
- Adversarial transcript tests do not reveal prompts/secrets or cause tool execution.
- Quality is evaluated on a representative, permission-cleared dataset.
- Provider failure and quota exhaustion are handled gracefully.

## Phase 8 — Integrations and developer experience

**Objective:** deliver reliable outbound business events and first connector.

Deliverables:
- Integration settings and encrypted credentials.
- Signed custom webhooks.
- Event catalogue and versioned payloads.
- Delivery log, retry, dead-letter, replay.
- SSRF protections and endpoint verification.
- API reference and example payloads.
- Select and implement the first CRM connector only after product-owner approval.

Exit criteria:
- Test receiver verifies signatures.
- Retry/replay is idempotent and audited.
- Integration outage does not lose source business events.
- Secrets are never returned or logged.

## Phase 9 — Subscription, payments, and invoices

**Objective:** monetize the platform with server-verified billing.

Deliverables:
- Plan catalogue and entitlements.
- Seat/storage/transcription quota enforcement.
- Subscription lifecycle and grace-period rules.
- Payment-provider adapter.
- Gateway checkout and signed webhook verification.
- Payment history.
- GST-aware invoice records and PDF generation after tax review.
- Billing permissions and audit trail.

Exit criteria:
- Frontend redirect alone cannot activate entitlements.
- Duplicate gateway notifications do not double-charge or duplicate invoice records.
- Plan limits are enforced by backend services.
- Sandbox test suite passes before live credentials are enabled.

## Phase 10 — Production hardening and launch

**Objective:** validate operational readiness, not merely that the screens work.

Deliverables:
- Threat model review and security testing.
- Dependency/container scanning and remediation.
- Load and performance testing.
- Database indexes and query tuning based on observed workloads.
- Production backup policy and restore drill.
- Object-storage retention and recovery checks.
- Alerts for API errors, latency, queue backlog, worker failures, storage, payment, and webhook delivery.
- Runbooks for incidents, rollback, key rotation, and support.
- Privacy/consent/retention review.
- Production environment configuration and release checklist.
- User acceptance testing and staged rollout.

Exit criteria:
- All release gates in Section 14 pass.
- Backup restoration is demonstrated.
- Rollback/recovery is demonstrated.
- Critical/high security findings are closed.
- Support and incident ownership are defined.

## Phase 11 — Post-launch improvements and portability

**Objective:** improve based on real usage and prepare future platform migration.

Deliverables:
- Review adoption, latency, error, AI cost, storage, and queue metrics.
- Prioritize improvements from user feedback.
- Reassess database and queue capacity.
- Test restoring database and objects in a separate environment.
- Document migration from Vercel/Render to an alternative provider.
- Add infrastructure-as-code as complexity and team size justify it.
- Consider service extraction only when measurable scaling/team boundaries require it.

Exit criteria:
- Migration runbook exists and has been rehearsed in a non-production environment.
- No core business logic depends on a single hosting provider's proprietary runtime.
- Scaling decisions are evidence-based.

---

# 16. CI/CD and Release Workflow

## 16.1 Pull request workflow

For every pull request:
1. Format and lint.
2. Run frontend and backend unit tests.
3. Run backend integration tests where practical.
4. Validate OpenAPI changes.
5. Run dependency and secret scanning.
6. Build frontend and Docker images.
7. Run relevant authorization/idempotency tests.
8. Require review before merge to protected branches.

## 16.2 Staging deployment

- Merge to the agreed integration branch triggers staging deployment.
- Deploy immutable/versioned artifacts.
- Run database migrations using a controlled release step.
- Run health checks and smoke tests.
- Test primary user journeys.
- Verify logs and error rates.
- Promote only after owner/QA approval.

## 16.3 Production deployment

- Production deploy requires an approved release/tag.
- Use environment-specific secrets and configuration.
- Deploy backward-compatible database changes.
- Run smoke tests after deployment.
- Monitor service health and business-critical metrics.
- Roll back application version if health checks fail; use a documented database recovery plan if migration rollback is not safe.
- Keep a release record with version, migration, deployment time, and operator/approval.

---

# 17. Observability, Reliability, and Operations

## 17.1 Logging

- Structured JSON logs.
- Correlation/request ID across API and worker jobs.
- Include tenant ID only where safe and necessary for diagnostics.
- Never log passwords, tokens, API secrets, full audio, or unnecessary transcript content.
- Define log retention and access permissions.

## 17.2 Metrics and alerts

Monitor:
- API request rate, latency, error rate.
- Database connection pool, slow queries, storage growth.
- Queue depth, oldest job age, retry/dead-letter count.
- Transcription success/failure, duration, provider errors, cost.
- Webhook delivery success/failure and retry age.
- Payment verification failures.
- Android device last-sync age and ingestion rejection reasons.
- Backup completion and restore test status.

Alerts must have an owner and a documented response action. Avoid noisy alerts without an operational purpose.

## 17.3 Reliability and recovery

- Define RPO (acceptable data-loss window) and RTO (acceptable recovery time) before production launch.
- Automate database backups and verify restore regularly.
- Version and back up critical configuration.
- Ensure object-storage lifecycle/deletion policies do not accidentally remove required business records.
- Use graceful shutdown and worker job acknowledgement semantics.
- Document dependency outages and degraded modes.

---

# 18. Performance and Scalability Requirements

- Server-side pagination for large lists.
- Index tenant ID with common filter/sort columns where query patterns support it.
- Use asynchronous jobs for audio, exports, scheduled reports, and webhook delivery.
- Set request, upload, audio-duration, and export limits.
- Use caching only for data with clear invalidation rules.
- Avoid N+1 database queries; inspect query plans.
- Use connection pooling and sensible worker concurrency.
- Do not split into microservices until there is a measurable scaling, reliability, or team-ownership reason.
- Define target organizations, users, calls/day, average audio length, and report concurrency before final capacity planning.

---

# 19. Risks and Open Decisions

| Risk / decision | Why it matters | Required resolution |
|---|---|---|
| Target customer segment | Impacts roles, metrics, workflows | Choose education, sales, call centre, or general business first |
| Android recording | May be blocked/restricted | Validate exact devices, OS, distribution policy, consent |
| Metadata-only MVP | Determines core value without recording | Confirm whether acceptable for first release |
| Initial languages | Accuracy/cost varies | Benchmark Marathi, Hindi, English or required languages |
| Employee visibility | Impacts privacy and permissions | Decide own-only vs configurable team access |
| First CRM | Integration effort | Select first provider for MVP |
| Payment gateway | Billing complexity | Select provider and tax requirements |
| Scale assumptions | Drives infrastructure and cost | Estimate organizations, employees, calls/day, audio duration |
| Metric definitions | Prevents misleading reports | Approve formulas for working hours, never attended, connected |
| Retention policy | Audio/transcripts are sensitive | Set schedule with legal review |
| Queue choice | Changes retry/operations model | Select after async workload and hosting constraints are validated |
| Object-storage provider | Cost, region, egress, durability | Select after cost/privacy comparison |
| AI provider | Quality, language, privacy, cost | Benchmark before committing |

## Questions to close before implementation

1. Who is the first target customer?
2. Is Android call recording mandatory, or can MVP start with permitted call metadata and user-provided recordings?
3. Which transcription languages are required at launch?
4. What can employees and managers see?
5. Which CRM and payment gateway should be integrated first?
6. Expected organizations, employees, calls/day, and average call duration?
7. Exact definitions for call outcomes and report metrics?
8. Which object-storage and queue providers fit the initial budget and region requirements?

---

# 20. Definition of Done

A feature is done only when:
- Requirement and permission rules are documented.
- UI includes loading, empty, success, failure, and permission-denied states.
- Backend validation and authorization are implemented.
- Tenant isolation is tested.
- Unit and integration tests pass.
- Sensitive actions are audited.
- API documentation is updated.
- Monitoring is added where operationally relevant.
- Responsive and accessible behaviour is checked.
- Security/privacy implications are reviewed.
- Staging acceptance is complete.
- Deployment and rollback implications are understood.
- No platform-specific dependency has been introduced without documentation.

A phase is complete only when its exit criteria pass and the product owner approves moving to the next phase.

---

# Appendix A — Screenshot-Derived Scope

The supplied screenshots visibly establish:

- **Call Logs:** date, type, number, contact, employee, duration, SIM/source, device, recording indicator, lead status, follow-up, notes, deal status, export, filters, column controls, search, pagination.
- **Transcribe:** guided recording-to-transcript workflow; Pending/Completed states; transcribe, play, and view actions.
- **Reports:** summary and analysis tabs; call-type totals/durations; key metrics; call distribution chart; employee-level metrics and incoming/outgoing breakdown.
- **Opportunities Closed:** employee/date/status filters; key metrics; status chart; contact and employee activity table; close-deal action.
- **Integrations:** connection health counters; Connections/Delivery log/Developers tabs; CRM, automation, and custom webhook catalogue.
- **Subscription:** current plan, plan selection, add users, cancel plan, storage/transcription add-on, payment action, renewal details.
- **Invoices:** invoice number/date, subtotal, GST, total, currency, status, payment method, PDF action.
- **Settings:** organization profile, organization code, industry, team size, website, tax ID, address, working hours, break duration, password, subscription, invoice, email notification tabs.
- **Opportunities Closed dashboard:** employee/date/deal-status filters, client/deal metrics, deal-status chart, searchable table, and close-deal action.

These screenshots do not establish the reference product's internal database, APIs, source code, exact metric formulas, Android implementation, or undocumented backend behaviour. Those must be designed and validated independently.

---

# Appendix B — Recommended Repository Layout

A monorepo is recommended initially to keep API contracts, documentation, and coordinated releases easy to manage. Keep each deployable unit independently buildable.

```text
call-intelligence-platform/
├── apps/
│   ├── web/                    # Next.js + TypeScript
│   └── android/                 # Kotlin Android application
├── services/
│   ├── api/                     # Spring Boot modular monolith
│   ├── ai-service/              # FastAPI; introduce when needed
│   └── worker/                  # Background job entry point/process
├── packages/
│   └── api-contracts/           # OpenAPI specs/generated shared types
├── infra/
│   ├── docker/                  # Docker-related files
│   ├── compose/                 # Local development services
│   └── deployment/              # Environment/deployment documentation
├── docs/
│   ├── product/                 # PRD, user flows, screen inventory
│   ├── architecture/            # Diagrams and ADRs
│   ├── api/                     # API conventions
│   ├── security/                # Threat model and security checklist
│   ├── operations/              # Runbooks, backup, restore, rollback
│   └── decisions/               # Architecture Decision Records
├── .github/
│   └── workflows/               # CI/CD pipelines
├── .env.example                 # Placeholders only; never real secrets
└── README.md
```

Repository structure may be adjusted during implementation, but the separation of deployable units and documentation responsibilities must remain clear.

---

# Appendix C — Antigravity Development Rules

When using an AI coding agent such as Antigravity:

1. Give it the current phase only. Do not ask it to build the entire product in one prompt.
2. Ask it to inspect the existing repository before changing files.
3. Require a short implementation plan before substantial edits.
4. Require it to list files changed and explain why.
5. Do not allow it to silently change architecture, dependencies, database schema, or API contracts.
6. Require tests for every backend business rule and authorization boundary.
7. Require migrations for every database schema change.
8. Never paste production secrets into prompts or source files.
9. Review generated code, especially authentication, tenant isolation, file upload, payment, and AI processing.
10. Run tests and inspect the diff before accepting a phase.
11. Keep a `PHASE_STATUS.md` with completed tasks, test evidence, known issues, and the next approved task.
12. Commit working increments to Git before moving to the next phase.
13. Deploy to staging at phase boundaries; do not wait until the end to discover hosting problems.
14. Ask the agent to preserve existing working functionality and avoid unrelated refactors.
15. Treat AI-generated code as untrusted until reviewed and tested.

**Recommended working loop:** Plan → Implement a small vertical slice → Test → Review diff/security → Commit → Deploy to staging → Verify → Update phase status → Continue.

---

**End of PRD v2.0**
