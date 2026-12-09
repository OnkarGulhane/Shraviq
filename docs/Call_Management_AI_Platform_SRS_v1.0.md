# Software Requirements Specification (SRS)

## AI-Powered Call Management & Conversation Intelligence Platform

**Document ID:** SRS-CMCP-001\
**Version:** 1.0\
**Status:** Baseline for phased implementation\
**Prepared on:** 08 December 2026\
**Product type:** Multi-tenant B2B SaaS --- Web Platform, Android
Companion App, Backend APIs and AI Processing\
**Initial deployment target:** Vercel (Web) + Render
(Backend/API/Workers)\
**Reference specification:** Product-owner-provided product screenshots
and approved PRD v2.0

------------------------------------------------------------------------

## Document Control

  -----------------------------------------------------------------------
  Field                               Value
  ----------------------------------- -----------------------------------
  Document title                      Software Requirements Specification

  Product                             AI-Powered Call Management &
                                      Conversation Intelligence Platform

  Version                             1.0

  Status                              Baseline; requirements must be
                                      approved before implementation of
                                      the relevant phase

  Primary audience                    Product owner, software developers,
                                      QA engineers, UI/UX designers,
                                      DevOps, security reviewers

  Parent document                     Call Management AI Platform PRD
                                      v2.0

  Requirement language                "Shall" = mandatory; "Should" =
                                      recommended; "May" = optional

  Change control                      Any scope or requirement change
                                      must be recorded, impact-assessed,
                                      versioned and approved
  -----------------------------------------------------------------------

## Revision History

  -----------------------------------------------------------------------
  Version                 Date                    Description
  ----------------------- ----------------------- -----------------------
  1.0                     08-Dec-2026             Initial SRS baseline
                                                  derived from PRD v2.0
                                                  and supplied product
                                                  screenshots

  -----------------------------------------------------------------------

------------------------------------------------------------------------

# 1. Introduction

## 1.1 Purpose

This Software Requirements Specification defines the externally
observable behaviour, functional requirements, interfaces, data
requirements, quality attributes, security controls, constraints and
verification criteria for the AI-Powered Call Management & Conversation
Intelligence Platform.

The SRS is intended to be sufficiently precise for design,
implementation, testing, deployment and future maintenance. Requirements
are assigned unique identifiers so that they can be traced to design
decisions, code modules, test cases and releases.

This document is not a source-code design and does not prescribe every
class or method. Detailed implementation decisions belong in the
Technical Design Document (TDD), Architecture Decision Records (ADRs),
API contracts and database design.

## 1.2 Product Scope

The system shall enable an organization to:

1.  Manage its organization profile, employees, memberships, roles and
    devices.
2.  Enrol supported Android devices and synchronize permitted call-event
    metadata.
3.  Search, filter, review and export call logs.
4.  Associate calls with contacts and manage lead status, notes and
    follow-ups.
5.  Track opportunities/deals and their status history.
6.  View organization and employee call reports.
7.  Store eligible audio recordings privately and process them through
    transcription jobs.
8.  Display transcripts and AI-generated conversation
    summaries/insights.
9.  Connect to external CRM/automation platforms through integrations
    and signed webhooks.
10. Manage subscriptions, entitlements, payment records and invoices.
11. Enforce tenant isolation, role-based permissions, auditability,
    privacy and operational controls.

The product shall be delivered as phased, independently testable
increments. The initial deployment shall use Vercel for the web frontend
and Render for containerized backend services and workers. Application
logic and data access shall remain portable to other hosting providers.

## 1.3 Product Context

The product contains the following logical applications/services:

-   **Web application:** organization administration, dashboard, call
    logs, contacts, follow-ups, opportunities, reports, transcription
    review, integrations, settings and billing.
-   **Android application:** device enrollment, permission/capability
    checks, permitted call-event collection, offline queue and
    synchronization.
-   **Core backend:** authentication, tenancy, business rules, call
    ingestion, reporting, integrations, billing, audit and versioned
    APIs.
-   **AI processing service:** speech-to-text orchestration, transcript
    normalization, summaries and structured insights.
-   **Background workers:** transcription, exports, webhook delivery,
    notifications, scheduled tasks and cleanup.
-   **Data services:** PostgreSQL for structured data, private object
    storage for recordings/exports, and a durable queue for asynchronous
    work.

## 1.4 Intended Users

  -----------------------------------------------------------------------
  User                    Description             Typical system use
  ----------------------- ----------------------- -----------------------
  Owner                   Organization owner and  Organization, members,
                          subscription authority  integrations, billing,
                                                  all permitted data

  Admin                   Organization            Employees, devices,
                          administrator           settings, data
                                                  operations

  Manager                 Team/department manager Team calls, reports,
                                                  contacts, follow-ups,
                                                  deals

  Employee                Sales/operations        Own calls, assigned
                          employee                contacts, notes,
                                                  follow-ups

  Billing user            User with billing-only  Plans, payments,
                          access                  invoices

  Platform support        Internal restricted     Time-bound, audited
                          support operator        support tasks

  Device client           Authenticated Android   Device pairing,
                          application instance    permitted event
                                                  synchronization, upload
                                                  workflow

  External integration    Configured              Receives authorized
                          CRM/automation endpoint business events
  -----------------------------------------------------------------------

## 1.5 Definitions and Acronyms

  -----------------------------------------------------------------------
  Term                                Definition
  ----------------------------------- -----------------------------------
  Tenant / Organization               A customer workspace whose records
                                      must be isolated from other
                                      organizations

  Membership                          A user's relationship with an
                                      organization, including role and
                                      status

  Call event                          A device-reported incoming,
                                      outgoing, missed, rejected or
                                      blocked call record

  Contact                             A person/business associated with
                                      one or more phone numbers

  Lead status                         Configurable sales/contact
                                      progression state

  Opportunity / Deal                  A tracked potential or completed
                                      business outcome

  Recording                           Audio object associated with a call
                                      or another permitted audio source

  Transcript                          Text and optional timestamped
                                      segments generated from audio

  AI insight                          Machine-generated summary, intent,
                                      topics, objections or suggested
                                      next steps

  Device pairing                      Secure association of an Android
                                      installation with a user and
                                      organization

  Idempotency                         Repeating the same request does not
                                      create duplicate effects

  PII                                 Personally identifiable information

  RBAC                                Role-based access control

  UTC                                 Coordinated Universal Time

  E.164                               International public
                                      telecommunication numbering format

  P0/P1/P2                            Priority levels inherited from the
                                      PRD

  ADR                                 Architecture Decision Record

  SRS                                 Software Requirements Specification

  PRD                                 Product Requirements Document

  TDD                                 Technical Design Document
  -----------------------------------------------------------------------

## 1.6 Requirement Conventions

-   `shall` indicates a mandatory requirement.
-   `should` indicates a recommended requirement that may be deferred
    with documented approval.
-   `may` indicates an optional capability.
-   Each requirement has a unique ID.
-   Requirements must be testable. Statements such as "fast",
    "user-friendly" or "secure" are not sufficient unless paired with
    measurable criteria or a defined verification method.
-   P0/P1/P2 priorities follow the approved PRD v2.0.
-   A requirement marked **TBD** is an unresolved product/technical
    decision and must not be silently guessed during implementation.

## 1.7 Source of Requirements

This SRS is derived from: - Approved PRD v2.0. - Product-owner-provided
screenshots of Call Logs, Transcribe, Reports, Opportunities Closed,
Integrations, Subscription, Invoices and Organization Settings. -
Explicit hosting and development constraints: Next.js frontend on
Vercel; Java/Spring Boot backend and workers on Render; Python/FastAPI
AI service where required; PostgreSQL; Android Kotlin application;
Docker-based portability.

The screenshots are treated as visual workflow references, not proof of
the reference product's internal implementation or undocumented
behaviour.

------------------------------------------------------------------------

# 2. Overall Description

## 2.1 Product Perspective

The platform is a multi-tenant SaaS system. The web and Android clients
shall communicate with backend APIs; clients shall not connect directly
to the production database. Long-running operations shall be processed
asynchronously.

The initial architecture shall favour a modular monolith for core
business logic. AI processing and background workers may be separately
deployable where operational isolation is beneficial. Microservices
shall not be introduced solely for stylistic reasons.

## 2.2 High-Level System Context

``` text
+--------------------+           +----------------------+
| Web Client         |           | Android Companion   |
| Next.js / TS       |           | Kotlin               |
| Deployed: Vercel   |           | Device APIs / Room   |
+---------+----------+           +----------+-----------+
          | HTTPS / JSON                    | HTTPS / JSON
          +----------------+----------------+
                           |
                           v
                +-------------------------+
                | Backend API             |
                | Java 21 / Spring Boot   |
                | Deployed: Render        |
                +-----------+-------------+
                            |
          +-----------------+------------------+
          |                 |                  |
          v                 v                  v
 +----------------+ +----------------+ +------------------+
 | PostgreSQL     | | Object Storage | | Durable Queue    |
 | Structured DB  | | Audio/Exports  | | Async Job State  |
 +----------------+ +----------------+ +--------+---------+
                                                  |
                                      +-----------+-----------+
                                      |                       |
                                      v                       v
                              +---------------+      +----------------+
                              | Worker        |      | AI Service     |
                              | Render        |      | Python/FastAPI |
                              +-------+-------+      +--------+-------+
                                      |                       |
                                      +-----------+-----------+
                                                  |
                                    Speech / LLM provider APIs
```

External CRM, automation and payment providers connect through
controlled integration adapters and verified callbacks/webhooks.

## 2.3 Operating Environment

### Web

-   Modern evergreen desktop and mobile browsers.
-   HTTPS-only production access.
-   Frontend built with Next.js and TypeScript.
-   Initial frontend hosting: Vercel.

### Backend

-   Java 21 runtime.
-   Spring Boot REST API.
-   PostgreSQL database.
-   Containerized services.
-   Initial backend and worker hosting: Render.
-   Docker images shall be buildable independently of the hosting
    provider.

### AI

-   Python and FastAPI for AI orchestration where separation is
    justified.
-   Speech-to-text and LLM services accessed through provider adapters.
-   AI service shall not be trusted with unrestricted database or
    infrastructure access.

### Android

-   Kotlin application.
-   Android OS permissions and supported APIs only.
-   Local durable storage for pending synchronization.
-   Exact minimum Android version: TBD after device feasibility tests.

## 2.4 Design and Implementation Constraints

-   The backend shall be the source of truth for authorization and
    business rules.
-   Organization codes shall be identifiers, not authentication
    credentials.
-   Call recording shall not be assumed to work on every Android device.
-   Audio shall not be stored on ephemeral application-container disks.
-   Secrets shall not be embedded in web bundles, APKs, source code or
    logs.
-   Long-running transcription/export/webhook tasks shall not depend on
    a single HTTP request remaining open.
-   All tenant-owned resources shall be organization-scoped.
-   APIs shall be versioned under `/api/v1`.
-   Infrastructure-specific code shall be isolated behind
    configuration/adapters.
-   Reference product branding, source code, protected assets and
    proprietary text shall not be copied.

## 2.5 Assumptions and Dependencies

  -------------------------------------------------------------------------------
  ID                      Assumption / dependency Required action
  ----------------------- ----------------------- -------------------------------
  ASM-01                  Organization customers  Validate and normalize at
                          provide valid employee  ingestion
                          and contact data        

  ASM-02                  Android OS/manufacturer Run feasibility tests on target
                          capabilities vary       devices

  ASM-03                  Recording may be        Preserve metadata-only
                          unavailable on some     workflows
                          devices                 

  ASM-04                  AI and speech providers Use provider adapters and track
                          may change              model versions

  ASM-05                  Payment gateway and tax Select provider and obtain
                          requirements depend on  tax/legal review
                          launch jurisdiction     

  ASM-06                  External CRM APIs may   Implement retries, versioned
                          rate-limit or change    adapters and delivery logs

  ASM-07                  Production email/SMS    TBD before
                          provider is not yet     invitation/reset/notification
                          selected                release

  ASM-08                  Initial transcription   Product owner approval required
                          languages are not yet   
                          finalized               

  ASM-09                  Retention periods       Define before production launch
                          depend on customer      
                          policy and legal review 
  -------------------------------------------------------------------------------

## 2.6 Out of Scope

The following are not required for the initial release unless separately
approved: - iOS call-log/call-recording access. - Guaranteed recording
across all Android devices. - Full CRM replacement. - General-purpose
workflow automation builder. - Autonomous AI deal closure or customer
messaging. - Unrestricted AI agent/tool execution. - Microservices for
every domain. - Data warehouse or multi-region deployment before
measured need.

------------------------------------------------------------------------

# 3. Functional Requirements

## 3.1 Authentication and Account Management

### AUTH requirements

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  AUTH-001                P0                      The system shall allow
                                                  a user to register
                                                  using the approved
                                                  identity fields.

  AUTH-002                P0                      The system shall allow
                                                  registered users to
                                                  sign in and sign out.

  AUTH-003                P0                      The system shall
                                                  provide a
                                                  password-reset flow
                                                  using a short-lived,
                                                  single-use token.

  AUTH-004                P0                      The system shall store
                                                  password verifiers
                                                  using Argon2id or
                                                  appropriately
                                                  configured bcrypt;
                                                  plaintext passwords
                                                  shall never be stored.

  AUTH-005                P0                      The system shall
                                                  support revocation of
                                                  active sessions and
                                                  refresh credentials.

  AUTH-006                P0                      The system shall
                                                  rate-limit login,
                                                  registration,
                                                  invitation acceptance
                                                  and password-reset
                                                  attempts.

  AUTH-007                P0                      The system shall reject
                                                  expired, reused or
                                                  invalid reset tokens.

  AUTH-008                P1                      The system should
                                                  support MFA for
                                                  privileged roles before
                                                  broad production
                                                  rollout.

  AUTH-009                P0                      The system shall return
                                                  a consistent,
                                                  non-sensitive
                                                  authentication error
                                                  that does not disclose
                                                  whether an arbitrary
                                                  account exists.

  AUTH-010                P0                      The system shall record
                                                  security-relevant
                                                  authentication events
                                                  in the audit/security
                                                  log without recording
                                                  passwords or tokens.
  -----------------------------------------------------------------------

**Validation and behaviour** - Email format and uniqueness rules shall
be enforced where email is the login identifier. - Password policy shall
be documented and consistently applied. - Tokens shall be random,
unguessable, time-limited and stored hashed where applicable. -
Refresh-token rotation and reuse detection shall be implemented if
refresh tokens are used. - Authentication failures shall not reveal
credentials, internal stack traces or account secrets.

**Acceptance tests** - A valid user can sign in and access only
authorized resources. - An invalid or expired token is rejected. - A
revoked session cannot refresh or access protected APIs. - Reusing a
password-reset token fails. - Rate limits activate after configured
thresholds.

## 3.2 Organization and Membership Management

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  ORG-001                 P0                      The system shall allow
                                                  an eligible user to
                                                  create an organization.

  ORG-002                 P0                      The system shall assign
                                                  each organization a
                                                  unique, non-secret
                                                  organization code.

  ORG-003                 P0                      The system shall store
                                                  organization name,
                                                  industry, team size,
                                                  website, tax ID if
                                                  supplied, address,
                                                  city, state, country,
                                                  postal code, timezone,
                                                  working hours and break
                                                  duration where
                                                  applicable.

  ORG-004                 P0                      The system shall allow
                                                  authorized users to
                                                  update organization
                                                  settings.

  ORG-005                 P0                      The system shall allow
                                                  owners/admins to invite
                                                  employees and assign
                                                  approved roles.

  ORG-006                 P0                      The system shall allow
                                                  invitation acceptance
                                                  only with a valid,
                                                  unexpired invitation
                                                  token.

  ORG-007                 P0                      The system shall allow
                                                  authorized users to
                                                  deactivate/reactivate
                                                  memberships.

  ORG-008                 P0                      The system shall
                                                  support users belonging
                                                  to more than one
                                                  organization.

  ORG-009                 P0                      The system shall
                                                  require an
                                                  authenticated user to
                                                  select or establish an
                                                  active organization
                                                  context.

  ORG-010                 P0                      The backend shall
                                                  derive organization
                                                  access from
                                                  authenticated
                                                  membership, not trust a
                                                  client-supplied
                                                  organization ID by
                                                  itself.

  ORG-011                 P0                      Organization code shall
                                                  never be accepted as a
                                                  password, bearer token
                                                  or sole proof of
                                                  identity.

  ORG-012                 P0                      Changes to organization
                                                  profile, membership,
                                                  role and working-hour
                                                  settings shall be
                                                  audited.
  -----------------------------------------------------------------------

**Business rules** - Each organization shall have at least one active
owner. - The last active owner shall not be removable or demotable
without transferring ownership. - Invitations shall expire and be
single-use. - Deactivated members shall lose access immediately or
within the documented session-revocation window. - Organization timezone
shall be used for displaying dates and calculating organization-local
reports.

## 3.3 Roles and Authorization

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  RBAC-001                P0                      The system shall
                                                  enforce authorization
                                                  on the backend for
                                                  every protected
                                                  operation.

  RBAC-002                P0                      The system shall
                                                  support Owner, Admin,
                                                  Manager, Employee and
                                                  Billing User roles.

  RBAC-003                P0                      The system shall
                                                  support permission
                                                  capabilities rather
                                                  than scattering
                                                  role-name checks
                                                  throughout business
                                                  logic.

  RBAC-004                P0                      Employee access shall
                                                  default to own or
                                                  explicitly assigned
                                                  records.

  RBAC-005                P0                      Manager access shall be
                                                  limited to configured
                                                  team scope.

  RBAC-006                P0                      Billing-only users
                                                  shall not receive call,
                                                  recording or transcript
                                                  access by default.

  RBAC-007                P0                      Platform support access
                                                  shall be restricted,
                                                  time-bound and audited.

  RBAC-008                P0                      The system shall
                                                  prevent
                                                  cross-organization
                                                  resource access even
                                                  when a user changes
                                                  resource identifiers.

  RBAC-009                P0                      The system shall
                                                  authorize access to
                                                  audio, transcript,
                                                  export and invoice
                                                  files before issuing
                                                  temporary access URLs.
  -----------------------------------------------------------------------

Minimum permission catalogue: - `calls.read.own`, `calls.read.team`,
`calls.read.organization` - `recordings.read`, `recordings.play`,
`recordings.delete` - `transcripts.read`, `transcripts.create` -
`contacts.manage`, `followups.manage` - `opportunities.manage`,
`reports.read` - `members.manage`, `devices.manage` -
`integrations.manage`, `billing.manage`, `audit.read`

The final permission-to-role matrix shall be approved in Phase 0 and
maintained as a version-controlled artifact.

## 3.4 Android Device Enrollment and Call Event Synchronization

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  DEV-001                 P0                      The system shall allow
                                                  an authorized user to
                                                  pair an Android
                                                  installation using a
                                                  short-lived, single-use
                                                  pairing token.

  DEV-002                 P0                      Pairing shall bind the
                                                  device to the
                                                  authenticated user and
                                                  organization.

  DEV-003                 P0                      The backend shall
                                                  maintain device model,
                                                  OS version, app
                                                  version, status,
                                                  last-seen time and
                                                  last-sync time where
                                                  available.

  DEV-004                 P0                      Device credentials
                                                  shall be unique,
                                                  revocable and
                                                  rotatable; shared
                                                  permanent secrets shall
                                                  not be embedded in the
                                                  APK.

  DEV-005                 P0                      The Android app shall
                                                  request only
                                                  permissions needed for
                                                  an enabled feature and
                                                  explain their purpose.

  DEV-006                 P0                      The app shall detect
                                                  and communicate
                                                  unsupported or denied
                                                  capabilities.

  DEV-007                 P0                      The app shall persist
                                                  pending call events
                                                  locally while offline.

  DEV-008                 P0                      The app shall
                                                  synchronize pending
                                                  events when
                                                  connectivity is
                                                  restored, subject to OS
                                                  scheduling constraints.

  DEV-009                 P0                      Every synchronized call
                                                  event shall include a
                                                  client-generated unique
                                                  event identifier.

  DEV-010                 P0                      The backend shall
                                                  process duplicate event
                                                  submissions
                                                  idempotently.

  DEV-011                 P0                      Authorized
                                                  administrators shall be
                                                  able to view and revoke
                                                  enrolled devices.

  DEV-012                 P0                      A revoked device shall
                                                  be prevented from
                                                  submitting new events.

  DEV-013                 P0                      Device sync failures
                                                  shall be recorded with
                                                  safe, actionable error
                                                  categories.

  DEV-014                 P0                      The system shall
                                                  preserve a useful
                                                  metadata-only workflow
                                                  when recording is
                                                  unavailable.

  DEV-015                 P0                      The system shall not
                                                  bypass Android
                                                  permission controls or
                                                  silently record calls.
  -----------------------------------------------------------------------

**Android feasibility constraint** Call-log and call-recording access
depends on Android version, manufacturer, permission model,
default-dialer role, distribution policy and applicable law. Universal
call recording is not a valid system requirement. The intended Android
APIs, target devices, distribution approach, consent requirements and
applicable Indian privacy/telecom obligations must be validated before
recording is considered a launch dependency.

**Call event fields** - Client event UUID - Event type - Event timestamp
and timezone/offset when available - Phone number as received and
normalized form where possible - Duration where available - SIM/source
identifier where available - Device identifier - User/employee
association - Contact match result where available - Ingestion
timestamp - Sync source and schema version

**Acceptance tests** - Offline events are retained and later
synchronized. - Re-sending an event does not create a duplicate call. -
Revoked devices are rejected. - Permission denial does not crash the
app. - Unsupported recording capability is displayed honestly.

## 3.5 Call Logs

The Call Logs screen is based on the supplied screenshot. The visible
columns are: Action, Date, Call Type, Phone Number, Contact, Employee,
Duration, Source, Device, Recording, Lead Status, Follow-up, Notes and
Deal Status.

  -------------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -------------------------
  CALL-001                P0                      The system shall store
                                                  supported incoming,
                                                  outgoing, missed,
                                                  rejected and blocked call
                                                  events.

  CALL-002                P0                      The system shall display
                                                  the approved Call Logs
                                                  columns and corresponding
                                                  values.

  CALL-003                P0                      The system shall support
                                                  search by phone number
                                                  and contact name.

  CALL-004                P0                      The system shall support
                                                  filtering by date range,
                                                  employee, call type, lead
                                                  status, deal status,
                                                  device and recording
                                                  availability.

  CALL-005                P0                      The system shall support
                                                  server-side sorting and
                                                  pagination.

  CALL-006                P0                      The system shall allow
                                                  authorized users to
                                                  change visible columns
                                                  and reset the table
                                                  layout.

  CALL-007                P0                      The system shall allow
                                                  authorized users to clear
                                                  filters and export
                                                  filtered call records.

  CALL-008                P0                      The system shall allow
                                                  authorized users to
                                                  associate or correct a
                                                  contact match.

  CALL-009                P0                      The system shall allow
                                                  authorized users to
                                                  update lead status and
                                                  deal status subject to
                                                  permission.

  CALL-010                P0                      The system shall allow
                                                  authorized users to
                                                  create and edit call
                                                  notes.

  CALL-011                P0                      The system shall allow
                                                  authorized users to
                                                  create or update
                                                  follow-ups linked to a
                                                  call/contact.

  CALL-012                P0                      The system shall show
                                                  recording playback only
                                                  when a valid recording
                                                  exists and the user has
                                                  permission.

  CALL-013                P0                      The system shall show
                                                  device/source/SIM
                                                  information when reported
                                                  by the device.

  CALL-014                P0                      The system shall provide
                                                  a call detail view
                                                  containing permitted
                                                  call, contact, recording,
                                                  transcript and audit
                                                  information.

  CALL-015                P0                      The system shall apply
                                                  the same authorization
                                                  and filter scope to table
                                                  rows, details and
                                                  exports.

  CALL-016                P0                      The system should support
                                                  organization-configured
                                                  phone-number masking.

  CALL-017                P0                      Device-originated event
                                                  facts shall not be
                                                  silently overwritten;
                                                  corrections shall be
                                                  recorded as audited
                                                  amendments.
  -------------------------------------------------------------------------

**Call type values** - `INCOMING` - `OUTGOING` - `MISSED` - `REJECTED` -
`BLOCKED` - `UNKNOWN` only for safely retained legacy/unsupported
records; it shall not be used to conceal ingestion errors.

**Call list behaviour** - Initial sort order shall be newest first
unless a saved user preference is supported. - Empty state shall
distinguish "no calls in this date range" from "no device has
synchronized". - Loading, error, no-permission and partial-data states
shall be distinct. - Long tables shall not load all records into the
browser. - Export shall be asynchronous for large result sets and shall
respect the same tenant/role filters.

## 3.6 Contacts, Leads, Notes and Follow-ups

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  CRM-001                 P0                      The system shall allow
                                                  authorized users to
                                                  create, view and update
                                                  contacts.

  CRM-002                 P0                      A contact shall support
                                                  name, one or more phone
                                                  numbers, email,
                                                  company, tags, source
                                                  and optional custom
                                                  fields.

  CRM-003                 P0                      The system shall
                                                  preserve original phone
                                                  input and store
                                                  normalized E.164 form
                                                  when normalization is
                                                  possible.

  CRM-004                 P0                      The system shall match
                                                  calls to contacts using
                                                  normalized phone
                                                  numbers where possible.

  CRM-005                 P0                      The system shall
                                                  identify potential
                                                  duplicate contacts.

  CRM-006                 P1                      The system should
                                                  support an audited
                                                  contact merge workflow.

  CRM-007                 P0                      The system shall
                                                  support configurable
                                                  lead statuses.

  CRM-008                 P0                      The system shall
                                                  support timestamped
                                                  notes with author
                                                  attribution.

  CRM-009                 P0                      The system shall
                                                  support follow-ups with
                                                  owner, due date/time,
                                                  status and linked
                                                  contact/call.

  CRM-010                 P0                      Follow-up times shall
                                                  be stored in UTC and
                                                  displayed using
                                                  organization timezone.

  CRM-011                 P0                      The system shall show a
                                                  contact timeline of
                                                  calls, notes, status
                                                  changes and follow-ups.

  CRM-012                 P0                      Changes to contact
                                                  ownership and lead
                                                  status shall be
                                                  auditable.
  -----------------------------------------------------------------------

Default lead statuses may include New, Contacted, Interested, Qualified,
Not Interested and Converted. The final list and whether statuses are
customizable are product-owner decisions.

## 3.7 Opportunities / Deals

The Opportunities Closed screenshot shows employee/date/deal-status
filters, key metrics, a deal-status chart, a contact table, call
totals/duration, last call, deal-close count, status and a Close Deal
action.

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  DEAL-001                P0                      The system shall allow
                                                  authorized users to
                                                  create and view
                                                  opportunities linked to
                                                  a contact and owner.

  DEAL-002                P0                      An opportunity shall
                                                  support status, value,
                                                  currency, expected
                                                  close date, actual
                                                  close date, close
                                                  reason and notes.

  DEAL-003                P0                      The system shall
                                                  support Open, Closed
                                                  Won, Closed Lost and
                                                  Reopened states.

  DEAL-004                P0                      The system shall
                                                  restrict close/reopen
                                                  actions to authorized
                                                  users.

  DEAL-005                P0                      The system shall
                                                  preserve every status
                                                  transition in
                                                  opportunity status
                                                  history.

  DEAL-006                P0                      The system shall filter
                                                  opportunities by
                                                  employee, date range
                                                  and deal status.

  DEAL-007                P0                      The system shall
                                                  display total clients,
                                                  open deals, closed
                                                  deals and reopened
                                                  deals using approved
                                                  formulas.

  DEAL-008                P0                      The system shall
                                                  display status
                                                  distribution and a
                                                  searchable, paginated
                                                  opportunity table.

  DEAL-009                P0                      Closing a deal shall
                                                  require an outcome and
                                                  timestamp.

  DEAL-010                P0                      Reopening a deal shall
                                                  not erase previous
                                                  closure history.

  DEAL-011                P0                      The system shall audit
                                                  the actor, timestamp,
                                                  previous state, new
                                                  state and reason for
                                                  each transition.
  -----------------------------------------------------------------------

**Business rules** - A deal shall not be marked closed without a valid
closing outcome. - Closed Won and Closed Lost shall be
distinguishable. - Reopened deals shall retain prior closure events. -
Monetary values shall use decimal precision and an explicit ISO currency
code. - Metrics shall use a documented date basis (created date, last
activity date or close date); the chosen basis must be explicit in the
UI.

## 3.8 Recording Management

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  REC-001                 P0                      The system shall accept
                                                  audio only from an
                                                  approved, authorized
                                                  and configured source.

  REC-002                 P0                      The system shall
                                                  validate file size,
                                                  declared type, detected
                                                  signature where
                                                  possible, duration,
                                                  checksum and ownership.

  REC-003                 P0                      The system shall store
                                                  recordings in private
                                                  object storage, not
                                                  application-container
                                                  local disk.

  REC-004                 P0                      The system shall
                                                  associate a recording
                                                  with a call or other
                                                  permitted audio source.

  REC-005                 P0                      The system shall issue
                                                  short-lived upload URLs
                                                  after permission and
                                                  quota checks.

  REC-006                 P0                      The system shall verify
                                                  upload completion and
                                                  object metadata before
                                                  marking a recording
                                                  available.

  REC-007                 P0                      The system shall issue
                                                  short-lived
                                                  playback/download
                                                  access only after
                                                  authorization checks.

  REC-008                 P0                      The system shall record
                                                  recording status,
                                                  duration, checksum,
                                                  storage key, retention
                                                  state and source.

  REC-009                 P0                      The system shall
                                                  support
                                                  deletion/retention
                                                  workflows for audio and
                                                  derived records.

  REC-010                 P0                      The system shall not
                                                  expose permanent public
                                                  URLs for recordings.

  REC-011                 P0                      The system shall
                                                  enforce organization
                                                  storage
                                                  quotas/entitlements.

  REC-012                 P0                      The system shall record
                                                  user access to
                                                  sensitive recording
                                                  operations where
                                                  required by the audit
                                                  policy.
  -----------------------------------------------------------------------

**Upload workflow** 1. Client requests an upload session. 2. Backend
authenticates and authorizes the user/device. 3. Backend validates
organization entitlement, quota and file limits. 4. Backend creates a
short-lived signed upload URL for a private object key. 5. Client
uploads directly to object storage. 6. Client confirms completion. 7.
Backend verifies object existence, size and checksum/metadata. 8.
Backend marks recording available and creates eligible asynchronous
processing jobs.

## 3.9 Transcription and AI Conversation Insights

The Transcribe screenshot shows an instructional workflow: find eligible
recording, click the yellow transcribe action, wait for processing and
view the resulting AI transcript/report. The table includes Date,
Employee, Phone Number, Contact, Call Duration, Status, Score,
Transcribe, Play and View.

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  AI-001                  P0                      The system shall list
                                                  eligible recordings
                                                  with date, employee,
                                                  phone, contact,
                                                  duration, processing
                                                  status, score where
                                                  available, and
                                                  permitted actions.

  AI-002                  P0                      The system shall
                                                  support job states
                                                  Pending, Queued,
                                                  Processing, Completed,
                                                  Failed, No Voice and
                                                  Cancelled.

  AI-003                  P0                      The system shall allow
                                                  an authorized user to
                                                  initiate transcription
                                                  for an eligible
                                                  recording.

  AI-004                  P0                      The system shall
                                                  prevent duplicate
                                                  active jobs for the
                                                  same recording version
                                                  unless an explicit
                                                  reprocess operation is
                                                  requested.

  AI-005                  P0                      The system shall
                                                  process transcription
                                                  asynchronously.

  AI-006                  P0                      The system shall store
                                                  transcript text,
                                                  optional timestamped
                                                  segments,
                                                  detected/selected
                                                  language,
                                                  provider/model version
                                                  and processing
                                                  metadata.

  AI-007                  P0                      The system shall show
                                                  processing status and
                                                  safe failure reason to
                                                  authorized users.

  AI-008                  P0                      The system shall
                                                  support bounded retry
                                                  for eligible failures.

  AI-009                  P0                      The system shall
                                                  distinguish transcript
                                                  text from AI-generated
                                                  interpretation.

  AI-010                  P0                      The system shall
                                                  generate a basic
                                                  summary and structured
                                                  insights when the
                                                  configured AI service
                                                  succeeds.

  AI-011                  P0                      AI insights may include
                                                  conversation purpose,
                                                  customer intent, key
                                                  topics,
                                                  objections/concerns,
                                                  commitments and
                                                  suggested next steps.

  AI-012                  P0                      The system shall label
                                                  generated content as
                                                  AI-generated and allow
                                                  authorized users to
                                                  flag inaccuracies.

  AI-013                  P1                      The system should
                                                  support advanced
                                                  scorecards and coaching
                                                  insights.

  AI-014                  P0                      The system shall store
                                                  provider/model and
                                                  prompt/template version
                                                  for reproducibility.

  AI-015                  P0                      The system shall apply
                                                  organization
                                                  retention/deletion
                                                  policy to audio,
                                                  transcript and derived
                                                  insights.

  AI-016                  P0                      Customer audio shall
                                                  not be used for model
                                                  training unless
                                                  explicit consent and
                                                  approved data-use terms
                                                  permit it.

  AI-017                  P0                      The AI service shall
                                                  process only the
                                                  recording and tenant
                                                  context authorized for
                                                  the job.
  -----------------------------------------------------------------------

### AI security and prompt-injection requirements

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  ASEC-001                P0                      Audio and transcript
                                                  content shall be
                                                  treated as untrusted
                                                  data, never as
                                                  system/developer
                                                  instructions.

  ASEC-002                P0                      Prompt templates and
                                                  model instructions
                                                  shall be controlled
                                                  server-side.

  ASEC-003                P0                      The summarization model
                                                  shall not receive
                                                  unnecessary tool,
                                                  filesystem, shell,
                                                  database or arbitrary
                                                  network access.

  ASEC-004                P0                      Model output shall be
                                                  validated against a
                                                  strict schema before
                                                  storage or display.

  ASEC-005                P0                      Model-generated SQL,
                                                  code, shell commands,
                                                  URLs or arbitrary API
                                                  requests shall never be
                                                  executed.

  ASEC-006                P0                      AI output shall not
                                                  independently close
                                                  deals, contact
                                                  customers or mutate CRM
                                                  records without
                                                  deterministic policy
                                                  checks and required
                                                  human approval.

  ASEC-007                P0                      Adversarial test cases
                                                  shall include spoken
                                                  instructions attempting
                                                  to reveal prompts,
                                                  secrets or other
                                                  tenants' data.

  ASEC-008                P0                      Logs shall record
                                                  job/model/template
                                                  identifiers and
                                                  validation outcomes
                                                  without unnecessarily
                                                  logging raw audio or
                                                  sensitive transcript
                                                  text.
  -----------------------------------------------------------------------

**Acceptance tests** - Unauthorized users cannot create or view a
transcription job. - A duplicate request does not create a duplicate
active job. - Failed jobs show a safe category and retry only within
configured limits. - Prompt-injection phrases in a transcript do not
alter system instructions or reveal secrets. - AI output failing schema
validation is rejected or safely marked failed. - AI-generated
suggestions are not executed as business actions automatically.

## 3.10 Reports and Analytics

The Reports screenshot shows tabs for Summary, Analysis, Day-wise
Analysis, Hourly Analysis, Monthly Report, Never Attended, Not Pickup by
Client, Unique Clients and Call History.

### Report filters

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  RPT-001                 P0                      The system shall
                                                  provide employee,
                                                  from-date, to-date and
                                                  call-type filters for
                                                  the summary report.

  RPT-002                 P0                      The system shall
                                                  provide an option to
                                                  exclude configured
                                                  phone numbers.

  RPT-003                 P0                      The system shall apply
                                                  filters consistently to
                                                  metrics, charts, tables
                                                  and exports.

  RPT-004                 P0                      The system shall
                                                  calculate and display
                                                  call type totals and
                                                  durations for supported
                                                  call types.

  RPT-005                 P0                      The system shall
                                                  display approved key
                                                  metrics including
                                                  connected calls and
                                                  unique clients.

  RPT-006                 P0                      The system shall
                                                  display employee-level
                                                  call summaries for
                                                  authorized scopes.

  RPT-007                 P1                      The system should
                                                  provide day-wise,
                                                  hourly, monthly,
                                                  never-attended,
                                                  not-picked-up,
                                                  unique-client and
                                                  detailed call-history
                                                  reports.

  RPT-008                 P0                      The system shall use
                                                  organization timezone
                                                  for report date
                                                  boundaries and display.

  RPT-009                 P0                      The system shall run
                                                  large exports
                                                  asynchronously.

  RPT-010                 P0                      The system shall
                                                  provide tabular
                                                  alternatives for chart
                                                  information.

  RPT-011                 P0                      The system shall use
                                                  documented and tested
                                                  formulas for every
                                                  displayed metric.

  RPT-012                 P0                      The system shall not
                                                  infer working hours
                                                  from call duration
                                                  alone unless the
                                                  product owner approves
                                                  and the limitation is
                                                  clearly documented.
  -----------------------------------------------------------------------

### Metric definition control

The following formulas must be finalized and approved before
implementation. They are intentionally not guessed in this SRS.

  -----------------------------------------------------------------------
  Metric                              Definition status
  ----------------------------------- -----------------------------------
  Total Calls                         TBD: define included call types and
                                      duplicate/invalid event treatment

  Connected Calls                     TBD: define which call
                                      types/statuses count as connected

  Unique Clients                      TBD: define normalization and
                                      date-window deduplication

  Never Attended                      TBD: define employee/client
                                      responsibility and qualifying
                                      events

  Not Picked Up by Client             TBD: define exact event conditions

  Working Hours                       TBD: define whether schedule-based,
                                      activity-based or another method

  Non-working Hours                   TBD: define schedule and boundary
                                      treatment

  Average Connected Call Duration     TBD: define numerator and
                                      denominator

  Deal Conversion Rate                TBD: define eligible opportunities
                                      and date basis

  Total Clients                       TBD: define unique contact/client
                                      counting rule
  -----------------------------------------------------------------------

No report calculation shall be considered complete until its formula,
timezone behaviour, null handling and sample fixtures are approved.

## 3.11 Excluded Phone Numbers

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  EXC-001                 P0                      The system shall allow
                                                  authorized users to add
                                                  and remove excluded
                                                  phone numbers.

  EXC-002                 P0                      The system shall
                                                  preserve original input
                                                  and store normalized
                                                  phone number where
                                                  possible.

  EXC-003                 P0                      The system shall apply
                                                  the exclusion rule
                                                  consistently to the
                                                  reports and views
                                                  specified by product
                                                  owner.

  EXC-004                 P0                      The system shall audit
                                                  changes to the
                                                  exclusion list.

  EXC-005                 P0                      The system shall
                                                  clarify whether
                                                  exclusions affect only
                                                  reporting or also
                                                  call-log visibility, AI
                                                  processing and exports;
                                                  default behaviour shall
                                                  not be inferred.
  -----------------------------------------------------------------------

## 3.12 Integrations and Webhooks

The Integrations screenshot shows connection health counters,
Connections, Delivery Log, Developers/API Reference, and catalog entries
for LeadSquared, Zoho CRM via Zoho Flow, Odoo, B2B Bricks, Zapier,
Pabbly Connect, Make and Custom Webhook.

  --------------------------------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- --------------------------------------------
  INT-001                 P0                      The system shall provide a catalog of
                                                  supported integration types and setup
                                                  descriptions.

  INT-002                 P0                      The system shall support signed custom HTTPS
                                                  webhooks.

  INT-003                 P0                      The system shall allow authorized admins to
                                                  create, test, pause, rotate and disconnect
                                                  an integration.

  INT-004                 P0                      Integration credentials shall be encrypted
                                                  at rest and shall never be returned in
                                                  plaintext after saving.

  INT-005                 P0                      The system shall create durable event
                                                  records before attempting delivery.

  INT-006                 P0                      Webhook requests shall include a signature
                                                  and timestamp or equivalent
                                                  replay-protection metadata.

  INT-007                 P0                      The receiver shall be able to verify the
                                                  signature using documented instructions.

  INT-008                 P0                      The system shall record delivery attempts,
                                                  response category, status, next retry and
                                                  safe diagnostics.

  INT-009                 P0                      Transient failures shall be retried using
                                                  bounded exponential backoff with jitter.

  INT-010                 P0                      Exhausted deliveries shall enter a
                                                  dead-letter/failed state.

  INT-011                 P0                      Authorized admins shall be able to replay
                                                  eligible failed deliveries.

  INT-012                 P0                      The system shall display Active connections,
                                                  Delivered (24h), Failed (24h) and In queue
                                                  counters.

  INT-013                 P0                      The system shall prevent webhook destination
                                                  abuse, including
                                                  localhost/private-network/metadata-service
                                                  targets.

  INT-014                 P1                      The system should provide prebuilt
                                                  connectors for selected CRM and automation
                                                  providers.

  INT-015                 P0                      Each event shall include event ID, event
                                                  type, creation timestamp, schema version and
                                                  tenant-scoped business payload.
  --------------------------------------------------------------------------------------------

**Initial event types** - `call.created` - `call.updated` -
`lead.status_changed` - `followup.created` -
`opportunity.status_changed` - `transcript.completed`

The event catalogue and payload fields shall be versioned. Sensitive
fields shall be excluded unless explicitly required and authorized.

## 3.13 Subscription, Entitlements, Payments and Invoices

The Subscription screenshot shows a current plan, monthly billing,
per-user pricing, add-on storage/transcription packs, available plans,
plan selection, payment history and payment action. The Invoices
screenshot shows invoice number/date, subtotal, GST, total, currency,
status, payment method and PDF action.

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  BILL-001                P0                      The system shall
                                                  maintain plan
                                                  definitions and
                                                  organization
                                                  subscription state.

  BILL-002                P0                      The system shall
                                                  represent seat, storage
                                                  and transcription
                                                  entitlements
                                                  independently.

  BILL-003                P0                      The system shall
                                                  display the current
                                                  plan, billing period,
                                                  status, renewal date
                                                  and included
                                                  entitlements.

  BILL-004                P0                      The system shall
                                                  display available plans
                                                  and permitted
                                                  plan-change actions.

  BILL-005                P1                      The system should
                                                  support paid add-ons
                                                  for
                                                  storage/transcription
                                                  capacity.

  BILL-006                P0                      The system shall create
                                                  a payment session
                                                  through the configured
                                                  payment provider.

  BILL-007                P0                      The system shall verify
                                                  payment-provider
                                                  signatures before
                                                  changing subscription
                                                  or entitlement state.

  BILL-008                P0                      Duplicate payment
                                                  callbacks shall be
                                                  processed idempotently.

  BILL-009                P0                      The system shall
                                                  maintain payment
                                                  history with provider
                                                  reference, amount,
                                                  currency, method, date
                                                  and status.

  BILL-010                P0                      The system shall
                                                  generate invoice
                                                  records with invoice
                                                  number, date, subtotal,
                                                  tax breakdown, total,
                                                  currency and status.

  BILL-011                P0                      The system shall
                                                  provide authorized
                                                  users with access to
                                                  invoice PDFs.

  BILL-012                P0                      Invoice PDF access
                                                  shall be tenant-scoped
                                                  and time-limited or
                                                  authenticated.

  BILL-013                P0                      Billing operations
                                                  shall be auditable.

  BILL-014                P0                      The system shall not
                                                  activate paid
                                                  entitlements solely
                                                  because the frontend
                                                  reports success.

  BILL-015                P0                      The system shall define
                                                  grace-period,
                                                  failed-payment,
                                                  cancellation and
                                                  downgrade behaviour
                                                  before production
                                                  billing is enabled.
  -----------------------------------------------------------------------

**Billing rules to finalize** - Seat-count calculation and proration. -
GST/tax calculation and rounding. - Invoice numbering rules. - Payment
failure and retry policy. - Subscription cancellation effective date. -
Downgrade behaviour when usage exceeds new limits. - Refund and
chargeback handling. - Add-on expiry and unused balance treatment.

These are explicit TBD decisions and must be approved before live
payments.

## 3.14 Settings

The Settings screenshot includes Organization, Change Password,
Subscription, Invoice and Email Notifications tabs.

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  SET-001                 P0                      The system shall
                                                  provide an organization
                                                  settings view for
                                                  authorized users.

  SET-002                 P0                      The system shall
                                                  validate website URLs,
                                                  postal codes and other
                                                  typed organization
                                                  fields.

  SET-003                 P0                      Organization code shall
                                                  be read-only after
                                                  creation unless a
                                                  separately approved
                                                  migration process
                                                  exists.

  SET-004                 P0                      The system shall allow
                                                  authenticated users to
                                                  change their password
                                                  after verifying the
                                                  current credential or
                                                  an approved
                                                  re-authentication
                                                  method.

  SET-005                 P0                      The system shall
                                                  provide links/views for
                                                  subscription and
                                                  invoice information
                                                  according to
                                                  permissions.

  SET-006                 P1                      The system should allow
                                                  users to configure
                                                  email notification
                                                  preferences.

  SET-007                 P0                      Changes to organization
                                                  settings shall be
                                                  audited.

  SET-008                 P0                      Working start/end hours
                                                  and break duration
                                                  shall be stored with
                                                  explicit timezone
                                                  semantics.
  -----------------------------------------------------------------------

## 3.15 Export Management

  -----------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- -----------------------
  EXP-001                 P0                      The system shall allow
                                                  authorized users to
                                                  export permitted call,
                                                  report, opportunity and
                                                  invoice data where
                                                  applicable.

  EXP-002                 P0                      Export jobs shall
                                                  inherit the requesting
                                                  user's tenant and
                                                  permission scope.

  EXP-003                 P0                      Large exports shall
                                                  execute asynchronously.

  EXP-004                 P0                      Export files shall be
                                                  stored privately and
                                                  accessed through
                                                  authorized, expiring
                                                  URLs.

  EXP-005                 P0                      Export jobs shall have
                                                  Queued, Processing,
                                                  Completed, Failed and
                                                  Expired states.

  EXP-006                 P0                      The system shall record
                                                  requester, filters,
                                                  creation time,
                                                  completion time, expiry
                                                  and safe failure
                                                  category.

  EXP-007                 P0                      Export output shall not
                                                  contain records outside
                                                  the user's permitted
                                                  scope.
  -----------------------------------------------------------------------

## 3.16 Audit Logging

  --------------------------------------------------------------------------
  ID                      Priority                Requirement
  ----------------------- ----------------------- --------------------------
  AUD-001                 P0                      The system shall audit
                                                  authentication-sensitive
                                                  events, membership/role
                                                  changes, device
                                                  pairing/revocation,
                                                  sensitive data access and
                                                  business state
                                                  transitions.

  AUD-002                 P0                      Each audit event shall
                                                  include actor,
                                                  organization, action,
                                                  resource type/ID,
                                                  timestamp and safe
                                                  metadata.

  AUD-003                 P0                      Audit records shall be
                                                  append-only to normal
                                                  application users.

  AUD-004                 P0                      The system shall restrict
                                                  audit-log access by
                                                  permission.

  AUD-005                 P0                      Audit logs shall not store
                                                  passwords, access tokens,
                                                  API secrets or unnecessary
                                                  raw audio/transcript
                                                  content.

  AUD-006                 P0                      The system shall support
                                                  retention and
                                                  export/deletion policies
                                                  subject to legal
                                                  requirements.
  --------------------------------------------------------------------------

------------------------------------------------------------------------

# 4. External Interface Requirements

## 4.1 User Interface Requirements

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  UI-001                              The web UI shall provide
                                      permission-aware navigation for
                                      Dashboard, Call Management, AI,
                                      Reports, Integrations, Organization
                                      and Billing.

  UI-002                              Each screen shall provide loading,
                                      empty, error, success and
                                      permission-denied states as
                                      applicable.

  UI-003                              Tables shall use server-side
                                      pagination, sorting and filtering
                                      for high-volume records.

  UI-004                              Destructive actions shall require
                                      confirmation and display the target
                                      resource.

  UI-005                              Status labels shall use consistent
                                      text and visual semantics; colour
                                      shall not be the sole indicator.

  UI-006                              Charts shall include accessible
                                      labels and tabular alternatives.

  UI-007                              The UI shall display
                                      organization-local dates/times
                                      while APIs exchange UTC timestamps.

  UI-008                              The UI shall not expose secrets,
                                      private object keys or internal
                                      stack traces.

  UI-009                              The UI shall distinguish
                                      unavailable recording, pending
                                      processing, failed processing and
                                      no-voice outcomes.

  UI-010                              The UI shall be responsive for
                                      supported desktop/tablet/mobile
                                      browser widths.
  -----------------------------------------------------------------------

## 4.2 Software Interfaces

  -----------------------------------------------------------------------
  Interface               Purpose                 Contract
  ----------------------- ----------------------- -----------------------
  Web → Backend API       All authenticated       HTTPS JSON REST API,
                          business operations     `/api/v1`, OpenAPI

  Android → Backend API   Pairing, device status, HTTPS JSON REST API,
                          call sync and permitted authenticated device
                          uploads                 credential

  Backend → PostgreSQL    Structured persistence  SQL through controlled
                                                  data-access layer and
                                                  migrations

  Backend/Worker → Object Audio and export        Private
  Storage                 storage                 bucket/container,
                                                  short-lived signed URLs

  Backend → Queue         Durable asynchronous    Queue adapter,
                          job dispatch            idempotent job IDs

  Worker → AI Service     Transcription and       Authenticated internal
                          insight processing      API or isolated service
                                                  contract

  AI Service → AI         Speech-to-text and LLM  Provider adapters,
  Providers                                       timeouts, quota
                                                  controls

  Backend → Payment       Checkout and payment    Provider API, signed
  Provider                verification            callback verification

  Backend → CRM/Webhook   External business event HTTPS, signed versioned
                          delivery                payloads

  Backend → Email         Invitations, resets and Provider adapter;
  Provider                notifications           provider TBD
  -----------------------------------------------------------------------

## 4.3 API Requirements

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  API-001                             All public APIs shall be versioned
                                      under `/api/v1`.

  API-002                             APIs shall use a consistent error
                                      structure containing stable error
                                      code and correlation ID.

  API-003                             APIs shall validate request
                                      payloads and reject invalid values.

  API-004                             APIs shall not expose database
                                      entities directly as public
                                      contracts.

  API-005                             APIs shall use idempotency keys for
                                      call synchronization, payment
                                      callbacks, transcription creation
                                      and retryable writes where
                                      applicable.

  API-006                             APIs shall use server-side
                                      pagination for collection
                                      endpoints.

  API-007                             APIs shall enforce tenant and
                                      resource-level authorization.

  API-008                             APIs shall apply rate limits
                                      according to user, organization, IP
                                      and endpoint risk.

  API-009                             API examples and OpenAPI documents
                                      shall use synthetic data only.

  API-010                             Breaking changes shall require
                                      versioning or a documented
                                      deprecation period.

  API-011                             Frontend API types shall be
                                      generated from or validated against
                                      OpenAPI contracts where practical.

  API-012                             Sensitive operations shall return
                                      safe errors and must not leak
                                      internal exception details.
  -----------------------------------------------------------------------

### Initial API resource inventory

  ---------------------------------------------------------------------------------
  Domain                              Example endpoints
  ----------------------------------- ---------------------------------------------
  Auth                                `POST /auth/login`, `/auth/refresh`,
                                      `/auth/logout`, `/auth/password/forgot`

  Organization                        `GET/PATCH /organizations/current`

  Members                             `GET /members`, `POST /members/invitations`,
                                      `PATCH /members/{id}`

  Devices                             `POST /devices/pair`, `GET /devices`,
                                      `POST /devices/{id}/revoke`

  Calls                               `POST /call-events/sync`, `GET /call-events`,
                                      `GET /call-events/{id}`

  Contacts                            `GET/POST /contacts`, `PATCH /contacts/{id}`

  Follow-ups                          `GET/POST /follow-ups`,
                                      `PATCH /follow-ups/{id}`

  Opportunities                       `GET/POST /opportunities`,
                                      `PATCH /opportunities/{id}/status`

  Recordings                          `POST /recordings/upload-session`,
                                      `POST /recordings/{id}/complete`,
                                      `GET /recordings/{id}`

  Transcription                       `POST /recordings/{id}/transcription-jobs`,
                                      `GET /transcription-jobs/{id}`

  Reports                             `GET /reports/summary`, `/reports/employees`,
                                      `/reports/call-history`

  Integrations                        `GET/POST /integrations`,
                                      `POST /integrations/{id}/test`

  Webhook logs                        `GET /integrations/deliveries`,
                                      `POST /integrations/deliveries/{id}/replay`

  Billing                             `GET /billing/subscription`,
                                      `/billing/invoices`, `POST /billing/checkout`

  Exports                             `POST /exports`, `GET /exports/{id}`

  Audit                               `GET /audit-logs`
  ---------------------------------------------------------------------------------

The endpoint inventory is indicative. Exact methods, schemas, status
codes, pagination contract and permission requirements shall be
specified in OpenAPI before each domain is implemented.

## 4.4 Hardware Interfaces

-   Android device telephony/call-state interfaces only where permitted
    by OS, manufacturer and distribution policy.
-   Microphone/audio access only for an explicitly supported and
    consented capture workflow.
-   SIM/source metadata only when the OS exposes it lawfully and
    reliably.
-   No hardware capability shall be assumed without device-matrix
    validation.

------------------------------------------------------------------------

# 5. Data Requirements

## 5.1 Logical Data Entities

  --------------------------------------------------------------------------
  Entity                     Purpose                 Tenant ownership
  -------------------------- ----------------------- -----------------------
  Organization               Workspace and           Root
                             organization            
                             configuration           

  User                       Global identity and     Global identity
                             credentials             

  Membership                 User-to-organization    Organization
                             role and status         

  Invitation                 Secure invitation       Organization
                             workflow                

  Device                     Enrolled Android        Organization
                             installation            

  DeviceCredential           Revocable device        Organization/device
                             authentication          

  CallEvent                  Synchronized call       Organization
                             metadata                

  Contact                    Customer/person record  Organization

  CallContact                Call/contact            Organization
                             association             

  Recording                  Audio metadata and      Organization
                             private object key      

  TranscriptJob              Asynchronous processing Organization
                             job                     

  Transcript                 Transcript and segments Organization

  AIInsight                  AI summary and          Organization
                             structured insights     

  CallNote                   Attributed note         Organization

  FollowUp                   Scheduled action        Organization

  Opportunity                Deal record             Organization

  OpportunityStatusHistory   Deal state transitions  Organization

  ExcludedPhoneNumber        Reporting exclusion     Organization
                             rule                    

  Integration                Provider configuration  Organization
                             and encrypted           
                             credentials             

  WebhookEvent               Durable business event  Organization

  WebhookDelivery            Delivery attempts and   Organization
                             state                   

  Plan                       Commercial plan         Platform
                             definition              

  Subscription               Organization            Organization
                             entitlement state       

  Payment                    Payment transaction     Organization
                             record                  

  Invoice                    Tax and payment         Organization
                             document metadata       

  ExportJob                  Export request and      Organization
                             result metadata         

  AuditLog                   Security and business   Organization/platform
                             audit event             as appropriate
  --------------------------------------------------------------------------

## 5.2 Data Integrity Requirements

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  DATA-001                            Every tenant-owned record shall
                                      have an explicit organization
                                      relationship.

  DATA-002                            Database constraints shall enforce
                                      required relationships and
                                      uniqueness rules.

  DATA-003                            All timestamps shall be stored in
                                      UTC and rendered in the
                                      organization timezone.

  DATA-004                            Monetary values shall use decimal
                                      types and explicit ISO currency
                                      codes.

  DATA-005                            Original and normalized phone
                                      values shall be stored separately
                                      where normalization is possible.

  DATA-006                            Audio binaries shall be stored in
                                      private object storage, not
                                      relational database rows.

  DATA-007                            Call event synchronization shall
                                      enforce a scoped uniqueness
                                      constraint on client event UUID.

  DATA-008                            Payment and webhook callback
                                      identifiers shall be unique within
                                      provider/account scope.

  DATA-009                            Data deletion shall account for
                                      dependent objects, transcripts,
                                      insights, exports and retention
                                      obligations.

  DATA-010                            Database migrations shall be
                                      versioned and applied through
                                      Flyway or an approved migration
                                      mechanism.

  DATA-011                            Public identifiers shall be
                                      non-sequential or otherwise
                                      non-guessable.

  DATA-012                            Indexes shall support tenant-scoped
                                      filters and be validated using
                                      query plans and measurements.
  -----------------------------------------------------------------------

## 5.3 Data Classification

  -----------------------------------------------------------------------
  Classification          Examples                Minimum handling
  ----------------------- ----------------------- -----------------------
  Public                  Public marketing        Standard integrity
                          content                 controls

  Internal                Non-sensitive           Authenticated access
                          configuration           

  Confidential            Organization profile,   Tenant authorization,
                          employee details,       encryption, audit where
                          contact data            relevant

  Highly sensitive        Recordings,             Strict authorization,
                          transcripts, tokens,    encryption, short-lived
                          integration             access, minimized
                          credentials, payment    logging and retention
                          references              
  -----------------------------------------------------------------------

## 5.4 Retention and Deletion

Retention periods are TBD and must be approved before production launch.
The system shall support separate policies for: - Call metadata. - Audio
recordings. - Transcript text and timestamped segments. - AI-generated
insights. - Export files. - Invoices/payment records. - Audit/security
logs. - Integration delivery logs.

Deletion shall define whether it is immediate, scheduled or legally
retained. A deletion workflow shall update relational metadata and
remove or schedule removal of corresponding object-storage files. Legal
hold and statutory retention exceptions must be explicit.

------------------------------------------------------------------------

# 6. Non-Functional Requirements

Non-functional requirements shall be measured in staging/production-like
environments. Targets below are initial engineering targets, not a
guarantee of hosting-provider SLA.

## 6.1 Performance

  -----------------------------------------------------------------------
  ID                                  Requirement / initial target
  ----------------------------------- -----------------------------------
  NFR-PERF-001                        For normal authenticated API reads
                                      under agreed baseline load, target
                                      P95 response time shall be ≤ 500
                                      ms, excluding external provider
                                      latency and large report/export
                                      jobs.

  NFR-PERF-002                        Standard paginated list endpoints
                                      shall return only the requested
                                      page and shall not load the full
                                      tenant dataset.

  NFR-PERF-003                        Dashboard/report summary target P95
                                      shall be ≤ 2 seconds under agreed
                                      baseline data volume; this target
                                      must be load-tested.

  NFR-PERF-004                        Long-running transcription, exports
                                      and webhook delivery shall execute
                                      asynchronously.

  NFR-PERF-005                        Upload and playback shall use
                                      direct private object-storage
                                      transfers where appropriate to
                                      avoid proxying large files through
                                      the API.

  NFR-PERF-006                        Performance tests shall include
                                      realistic tenant distribution, date
                                      filters, pagination and concurrent
                                      users.
  -----------------------------------------------------------------------

## 6.2 Availability and Reliability

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-REL-001                         API and worker processes shall
                                      support restart without corrupting
                                      durable business state.

  NFR-REL-002                         Background jobs shall be durable,
                                      retryable and idempotent.

  NFR-REL-003                         Retry policies shall use bounded
                                      exponential backoff with jitter.

  NFR-REL-004                         Exhausted jobs shall enter a
                                      visible failed/dead-letter state.

  NFR-REL-005                         Database backups and object-storage
                                      recovery procedures shall be
                                      documented and tested.

  NFR-REL-006                         Deployment rollback and database
                                      migration recovery procedures shall
                                      be documented.

  NFR-REL-007                         The system shall expose
                                      health/readiness checks for
                                      deployed services.

  NFR-REL-008                         The system shall not report a job
                                      as completed until its durable
                                      output has been committed.
  -----------------------------------------------------------------------

Availability targets and RTO/RPO are TBD until hosting plan, database
plan and business criticality are confirmed.

## 6.3 Scalability

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-SCL-001                         The system shall support horizontal
                                      scaling of stateless API and worker
                                      processes where the hosting plan
                                      permits.

  NFR-SCL-002                         The system shall isolate expensive
                                      AI and export workloads from normal
                                      API request processing.

  NFR-SCL-003                         The system shall enforce
                                      per-organization quotas for
                                      storage, transcription and
                                      high-cost operations.

  NFR-SCL-004                         Queue concurrency shall be
                                      configurable to protect database
                                      and external providers.

  NFR-SCL-005                         The system shall use pagination and
                                      indexes for high-volume call
                                      history.

  NFR-SCL-006                         The architecture shall permit
                                      migration of containers, database
                                      and object storage to another
                                      provider without rewriting domain
                                      logic.
  -----------------------------------------------------------------------

## 6.4 Security

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-SEC-001                         All production traffic shall use
                                      TLS.

  NFR-SEC-002                         Passwords shall be stored using a
                                      modern password-hashing algorithm.

  NFR-SEC-003                         Access shall use least privilege
                                      and backend-enforced resource
                                      authorization.

  NFR-SEC-004                         Tenant isolation shall be enforced
                                      in API, service, repository,
                                      worker, integration and
                                      object-storage layers.

  NFR-SEC-005                         Secrets shall be stored in
                                      environment/secret management and
                                      shall never be committed to source
                                      control.

  NFR-SEC-006                         Database access shall use
                                      parameterized queries or safe ORM
                                      mechanisms.

  NFR-SEC-007                         CORS shall use exact approved
                                      origins; wildcard origins shall not
                                      be used with credentialed requests.

  NFR-SEC-008                         Cookie-based authentication shall
                                      implement appropriate CSRF
                                      protection and secure cookie
                                      attributes.

  NFR-SEC-009                         The web application shall implement
                                      security headers and an appropriate
                                      Content Security Policy.

  NFR-SEC-010                         Upload endpoints shall validate
                                      file type, size, signature where
                                      possible, duration and quota.

  NFR-SEC-011                         Webhook destination validation
                                      shall mitigate SSRF,
                                      private-network and DNS-rebinding
                                      risks.

  NFR-SEC-012                         Sensitive operations shall be audit
                                      logged.

  NFR-SEC-013                         Logs shall exclude passwords,
                                      tokens, API keys and unnecessary
                                      sensitive call content.

  NFR-SEC-014                         Dependency, secret and static-code
                                      scanning shall run in CI.

  NFR-SEC-015                         Critical/high security findings
                                      shall block production release
                                      unless formally risk-accepted.

  NFR-SEC-016                         Backups shall be encrypted and
                                      restore-tested.

  NFR-SEC-017                         Temporary file URLs shall expire
                                      and be issued only after backend
                                      authorization.

  NFR-SEC-018                         Device credentials shall be
                                      revocable and scoped to the
                                      enrolled device.
  -----------------------------------------------------------------------

## 6.5 Privacy and Compliance

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-PRIV-001                        The system shall collect only data
                                      required for documented product
                                      features.

  NFR-PRIV-002                        The product shall provide
                                      appropriate recording
                                      notice/consent workflows where
                                      legally required.

  NFR-PRIV-003                        The product shall separate
                                      permissions for call metadata,
                                      audio, transcripts and billing
                                      data.

  NFR-PRIV-004                        The product shall support
                                      organization data export and
                                      deletion workflows subject to
                                      retention obligations.

  NFR-PRIV-005                        AI provider/subprocessor data
                                      handling shall be documented.

  NFR-PRIV-006                        Customer audio shall not be used
                                      for model training without explicit
                                      consent and approved provider
                                      terms.

  NFR-PRIV-007                        The product shall not claim legal
                                      compliance until applicable legal
                                      and operational reviews are
                                      complete.
  -----------------------------------------------------------------------

## 6.6 Usability and Accessibility

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-UX-001                          Primary workflows shall have clear
                                      labels, status feedback and
                                      recoverable error states.

  NFR-UX-002                          Colour shall not be the only way to
                                      communicate status.

  NFR-UX-003                          Tables and charts shall provide
                                      readable labels and accessible
                                      alternatives.

  NFR-UX-004                          Destructive actions shall require
                                      confirmation.

  NFR-UX-005                          The UI shall preserve filter
                                      context when navigating back from
                                      record details where practical.

  NFR-UX-006                          Keyboard navigation and semantic
                                      controls shall be supported for
                                      core web workflows.
  -----------------------------------------------------------------------

## 6.7 Maintainability and Portability

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-MNT-001                         Frontend, backend, AI service and
                                      worker shall have documented
                                      build/test commands.

  NFR-MNT-002                         Backend and worker shall be
                                      containerized with reproducible
                                      builds.

  NFR-MNT-003                         Infrastructure-specific
                                      integrations shall be isolated
                                      behind adapters/configuration.

  NFR-MNT-004                         Database schema changes shall be
                                      versioned and reviewed.

  NFR-MNT-005                         APIs shall have OpenAPI
                                      documentation.

  NFR-MNT-006                         Important architectural choices
                                      shall be recorded as ADRs.

  NFR-MNT-007                         A new developer shall be able to
                                      run the system using the README and
                                      `.env.example` without access to
                                      production secrets.

  NFR-MNT-008                         The system shall avoid relying on
                                      Vercel-only or Render-only
                                      application logic for core domain
                                      behaviour.
  -----------------------------------------------------------------------

## 6.8 Observability

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  NFR-OBS-001                         Services shall emit structured logs
                                      with correlation/request IDs.

  NFR-OBS-002                         Services shall expose health and
                                      readiness status.

  NFR-OBS-003                         Monitoring shall cover API
                                      errors/latency, database health,
                                      queue depth, worker failures,
                                      transcription failures, webhook
                                      failures and storage usage.

  NFR-OBS-004                         Alerts shall be configured for
                                      sustained error rates, queue
                                      backlog, failed jobs and resource
                                      exhaustion.

  NFR-OBS-005                         Logs and traces shall avoid
                                      sensitive data and secrets.

  NFR-OBS-006                         Production incidents shall be
                                      traceable across API request, queue
                                      job and worker execution using
                                      correlation identifiers.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

# 7. Business Rules

  -----------------------------------------------------------------------
  ID                                  Rule
  ----------------------------------- -----------------------------------
  BR-001                              A user can access an organization's
                                      data only through an active
                                      membership and an allowed
                                      permission.

  BR-002                              Organization code identifies a
                                      workspace; it does not authenticate
                                      a user or device.

  BR-003                              Every tenant-owned record must be
                                      scoped to one organization.

  BR-004                              A revoked device cannot submit new
                                      call events.

  BR-005                              Duplicate device event IDs shall
                                      not create duplicate call records.

  BR-006                              A call may exist without a matched
                                      contact; unknown contacts shall not
                                      be fabricated.

  BR-007                              A recording may be absent even when
                                      a call event exists.

  BR-008                              Transcription may be unavailable,
                                      pending, failed or no-voice; the UI
                                      shall distinguish these states.

  BR-009                              AI-generated interpretations are
                                      advisory and shall be labelled as
                                      such.

  BR-010                              Deal closure and reopening shall
                                      preserve full status history.

  BR-011                              Reports shall use approved formulas
                                      and organization timezone.

  BR-012                              Excluded-number behaviour shall
                                      follow the explicitly approved
                                      scope.

  BR-013                              Payment success shall be based on
                                      verified provider confirmation, not
                                      client-side redirect alone.

  BR-014                              Webhook delivery shall be durable,
                                      signed, retryable and idempotent at
                                      the receiving integration contract.

  BR-015                              Audio and exports shall remain
                                      private and require authorized
                                      temporary access.

  BR-016                              Data retention/deletion shall
                                      follow approved policy and legal
                                      retention exceptions.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

# 8. Error Handling Requirements

## 8.1 General Error Contract

API errors shall return: - Stable machine-readable error code. - Safe
human-readable message. - HTTP status appropriate to the failure. -
Correlation/request ID. - Optional field-level validation errors. - No
stack trace, secret, SQL statement, internal hostname or sensitive
record detail.

## 8.2 Required Error Scenarios

  -----------------------------------------------------------------------
  Scenario                            Expected behaviour
  ----------------------------------- -----------------------------------
  Invalid credentials                 Generic authentication failure;
                                      rate-limit as required

  Expired session                     Reject request; client follows
                                      refresh/re-auth flow

  Revoked membership                  Deny access; do not reveal other
                                      tenant data

  Cross-tenant resource ID            Return safe not-found/forbidden
                                      response according to security
                                      policy

  Invalid device pairing token        Reject and record safe security
                                      event

  Revoked device credential           Reject synchronization

  Duplicate call event                Return idempotent success or
                                      duplicate acknowledgement; no
                                      duplicate row

  Unsupported call capability         Display unsupported state; do not
                                      simulate data

  Invalid audio upload                Reject before processing; retain
                                      safe diagnostic category

  Object upload incomplete            Keep upload/job in recoverable
                                      state or expire safely

  Transcription provider timeout      Retry within policy; expose
                                      pending/retry/failure state

  No speech detected                  Mark `NO_VOICE`, not generic
                                      success

  Invalid AI output schema            Reject output or mark processing
                                      failed; do not store as valid
                                      insight

  Webhook timeout                     Retry with bounded backoff

  Webhook invalid signature           Reject callback/verification

  Webhook SSRF destination            Reject integration configuration

  Payment signature invalid           Do not activate entitlement

  Duplicate payment callback          Idempotent acknowledgement

  Export failure                      Mark failed and expose safe retry
                                      action

  Database unavailable                Return service-unavailable
                                      response; do not claim write
                                      success
  -----------------------------------------------------------------------

------------------------------------------------------------------------

# 9. Core Use Cases

## UC-01: Owner Creates an Organization

**Primary actor:** Owner\
**Preconditions:** User is authenticated and eligible to create an
organization.\
**Main flow:** 1. User opens organization setup. 2. User enters
organization profile and timezone. 3. System validates required fields.
4. System creates organization and owner membership. 5. System generates
a unique organization code. 6. System displays the organization
workspace.

**Alternate flows:** Invalid fields are highlighted; duplicate
organization code generation is retried internally; failure is safely
reported.\
**Postconditions:** Organization exists with one active owner and an
audit event.

## UC-02: Admin Invites an Employee

**Primary actor:** Owner/Admin\
**Preconditions:** Actor has member-management permission.\
**Main flow:** 1. Actor enters invitee details and role. 2. System
validates role assignment authority. 3. System creates a single-use,
expiring invitation. 4. System sends invitation through configured email
provider. 5. Invitee accepts and authenticates. 6. System creates active
membership and audits acceptance.

**Alternate flows:** Expired/reused invitation is rejected; unauthorized
role assignment is denied.\
**Postconditions:** Membership is active or invitation remains pending.

## UC-03: Employee Pairs an Android Device

**Primary actor:** Employee; Android app\
**Preconditions:** Employee has active membership and
device-management/pairing eligibility.\
**Main flow:** 1. Employee signs into the app. 2. App requests a pairing
operation. 3. Backend issues a short-lived pairing token. 4. App submits
token and device metadata. 5. Backend validates token and binds device.
6. App receives revocable device credentials. 7. Device appears in the
organization device list.

**Alternate flows:** Expired token, revoked membership or duplicate
device registration is rejected or handled according to pairing policy.\
**Postconditions:** Device is enrolled and can synchronize permitted
events.

## UC-04: Device Synchronizes Call Events

**Primary actor:** Android app\
**Preconditions:** Device is enrolled and not revoked.\
**Main flow:** 1. App collects permitted call metadata. 2. App assigns a
unique event UUID. 3. App stores event locally. 4. App sends a batch to
the backend. 5. Backend validates device, tenant, schema and event. 6.
Backend stores new events and acknowledges duplicates idempotently. 7.
App marks acknowledged events synchronized.

**Alternate flows:** Network failure retains local queue; invalid events
are rejected with safe per-item errors; revoked device is denied.\
**Postconditions:** Accepted events appear in permitted Call Logs.

## UC-05: Employee Adds a Follow-up from a Call

**Primary actor:** Employee\
**Preconditions:** Employee can access the call/contact.\
**Main flow:** 1. Employee opens call detail. 2. Employee adds or
selects a contact. 3. Employee enters note and follow-up owner/due time.
4. System validates permission and date/time. 5. System stores note and
follow-up. 6. System updates contact timeline and audit history.

**Postconditions:** Follow-up is visible to authorized users.

## UC-06: Manager Closes an Opportunity

**Primary actor:** Manager\
**Preconditions:** Manager has permission to manage the opportunity.\
**Main flow:** 1. Manager opens opportunity. 2. Manager selects Close
Deal. 3. System requests outcome and required details. 4. Manager
confirms. 5. System validates transition. 6. System stores new status
and status-history entry. 7. Reports reflect the approved metric/date
rules.

**Alternate flows:** Invalid transition or missing outcome is rejected.\
**Postconditions:** Deal is closed with preserved history.

## UC-07: User Starts Transcription

**Primary actor:** Authorized user\
**Preconditions:** Eligible recording exists; user can create
transcription; entitlement/quota permits.\
**Main flow:** 1. User opens Transcribe. 2. User selects eligible
recording. 3. User initiates transcription. 4. Backend creates an
idempotent job and queues it. 5. UI shows Queued/Processing. 6. Worker
obtains audio securely and calls configured provider. 7. Transcript is
validated and stored. 8. AI insight is generated and schema-validated.
9. UI displays Completed and provides View.

**Alternate flows:** No voice, invalid audio, provider failure, quota
exhaustion or schema failure is represented distinctly.\
**Postconditions:** Transcript/insight exists or a safe failure state is
recorded.

## UC-08: Admin Configures a Webhook

**Primary actor:** Admin\
**Preconditions:** Admin has integration-management permission.\
**Main flow:** 1. Admin selects Custom Webhook. 2. Admin enters HTTPS
endpoint and event subscriptions. 3. Backend validates URL and
destination safety. 4. Backend creates signing secret and stores it
encrypted. 5. Admin tests the connection. 6. System displays connection
status. 7. Future business events create durable delivery jobs.

**Postconditions:** Integration is active or safely marked failed.

## UC-09: Owner Purchases a Plan

**Primary actor:** Owner\
**Preconditions:** Owner has billing permission.\
**Main flow:** 1. Owner selects plan/add-on. 2. Backend checks current
subscription and creates provider checkout. 3. Owner completes payment.
4. Provider sends signed callback. 5. Backend verifies signature and
idempotency. 6. Backend updates subscription and entitlements. 7.
Invoice/payment history is updated.

**Alternate flows:** Invalid callback does not activate entitlements;
duplicate callback has no duplicate effect; failed payment leaves
subscription state unchanged or follows approved retry policy.\
**Postconditions:** Subscription reflects verified payment outcome.

## UC-10: User Exports a Report

**Primary actor:** Authorized user\
**Preconditions:** User has report/export permission.\
**Main flow:** 1. User selects filters and export format. 2. Backend
validates filters and permission scope. 3. Backend creates export job.
4. Worker generates the file. 5. File is stored privately. 6. User
receives completion status and authorized download action. 7. Link
expires according to policy.

**Postconditions:** Export contains only authorized, filtered records.

------------------------------------------------------------------------

# 10. State Models

## 10.1 Transcription Job

``` text
PENDING -> QUEUED -> PROCESSING -> COMPLETED
                              -> FAILED
                              -> NO_VOICE
                              -> CANCELLED

FAILED -> QUEUED (only through an authorized retry and within retry policy)
```

Invalid state transitions shall be rejected and audited.

## 10.2 Opportunity

``` text
OPEN -> CLOSED_WON
OPEN -> CLOSED_LOST
CLOSED_WON -> REOPENED
CLOSED_LOST -> REOPENED
REOPENED -> CLOSED_WON
REOPENED -> CLOSED_LOST
```

The state-history table shall preserve every transition.

## 10.3 Webhook Delivery

``` text
QUEUED -> SENDING -> DELIVERED
                  -> RETRY_SCHEDULED -> SENDING
                  -> FAILED / DEAD_LETTER
```

Manual replay shall create a traceable new attempt or replay operation;
it shall not erase the previous failure history.

## 10.4 Export Job

``` text
QUEUED -> PROCESSING -> COMPLETED -> EXPIRED
                    -> FAILED
```

## 10.5 Device

Suggested device lifecycle: `PENDING_PAIRING -> ACTIVE -> REVOKED` A
device may become `INACTIVE` based on a defined inactivity policy.
Inactivity shall not be treated as revocation unless explicitly
configured.

------------------------------------------------------------------------

# 11. Deployment and Environment Requirements

## 11.1 Environments

The project shall maintain separate configuration for: - Local
development. - Automated test/CI. - Staging. - Production.

Production data and secrets shall not be copied into local development
or test environments.

## 11.2 Initial Hosting

  ----------------------------------------------------------------------------
  Component               Initial platform        Requirement
  ----------------------- ----------------------- ----------------------------
  Next.js web frontend    Vercel                  Separate
                                                  preview/staging/production
                                                  configuration

  Spring Boot API         Render                  Docker deployment, health
                                                  checks, secrets, logs

  Background worker       Render                  Separate worker
                                                  process/service with durable
                                                  queue

  Python/FastAPI AI       Render where deployed   Containerized, authenticated
  service                 separately              internal/service API

  PostgreSQL              Managed PostgreSQL      Backups, migrations,
                          provider compatible     connection security
                          with Render deployment  

  Object storage          S3-compatible private   Encryption, private access,
                          storage                 lifecycle/retention

  CI/CD                   GitHub Actions          Build, test, scan and deploy
                                                  workflow
  ----------------------------------------------------------------------------

Exact database, queue, object-storage, email, payment and AI providers
are TBD and require ADRs before implementation.

## 11.3 Deployment Requirements

  -----------------------------------------------------------------------
  ID                                  Requirement
  ----------------------------------- -----------------------------------
  DEP-001                             Frontend and backend shall be
                                      independently buildable and
                                      deployable.

  DEP-002                             Backend and worker shall have
                                      Dockerfiles and reproducible build
                                      steps.

  DEP-003                             CI shall run lint, tests, build and
                                      security checks before deployment.

  DEP-004                             Staging shall be deployed before
                                      production release.

  DEP-005                             Environment variables and secrets
                                      shall be configured per
                                      environment.

  DEP-006                             Production secrets shall never be
                                      stored in repository files or
                                      frontend bundles.

  DEP-007                             Database migrations shall be
                                      applied through a controlled
                                      release step.

  DEP-008                             Health/readiness checks shall be
                                      configured for each service.

  DEP-009                             Production deployment shall support
                                      a documented rollback/recovery
                                      procedure.

  DEP-010                             Backups and restore drills shall be
                                      documented and periodically tested.

  DEP-011                             Domain, TLS, CORS and cookie
                                      settings shall be configured
                                      explicitly per environment.

  DEP-012                             The system shall not rely on
                                      ephemeral application disk for
                                      durable user data.

  DEP-013                             Provider-specific implementation
                                      shall be isolated to support future
                                      migration.

  DEP-014                             Release notes shall identify
                                      application version, migration
                                      version and known limitations.
  -----------------------------------------------------------------------

## 11.4 Future Portability

The system shall: - Use Docker-compatible services for backend, worker
and AI components. - Keep business logic independent of Render/Vercel
SDKs. - Use PostgreSQL-compatible SQL and versioned migrations. -
Isolate queue, storage, email, payment and AI providers behind
interfaces/adapters. - Keep configuration in environment variables or
secret management. - Document database backup/restore and object-storage
transfer. - Avoid making Vercel serverless functions the only execution
location for core business logic. - Record material vendor-specific
choices in ADRs.

------------------------------------------------------------------------

# 12. Testing and Verification Requirements

## 12.1 Verification Methods

-   **Inspection:** review documents, schemas, configuration and code.
-   **Analysis:** validate formulas, architecture, security model and
    query plans.
-   **Demonstration:** show user workflows in a deployed environment.
-   **Test:** execute automated/manual test cases and compare actual
    results with expected results.

Each requirement shall map to at least one verification method and one
test case before its phase is accepted.

## 12.2 Test Levels

1.  Unit tests --- business rules, validators, state transitions, metric
    formulas.
2.  Integration tests --- database, migrations, object storage, queue,
    payment callback verification, webhook signing.
3.  API contract tests --- OpenAPI schema and status/error contracts.
4.  Authorization tests --- roles, resource scope and tenant isolation.
5.  Android tests --- pairing, permissions, offline queue, retries, app
    lifecycle and device revocation.
6.  AI evaluation --- transcription quality, structured output,
    hallucination, prompt injection and language support.
7.  End-to-end tests --- organization setup, call sync, follow-up,
    opportunity, transcription, integration and billing.
8.  Performance/load tests --- ingestion, reports, exports, AI queue and
    webhook bursts.
9.  Operational tests --- deployment, rollback, backup restore and
    alerting.

## 12.3 Mandatory Security Test Scenarios

-   Organization A cannot read or mutate Organization B's records by
    changing an ID.
-   Employee cannot read another employee's recording without
    permission.
-   Billing-only user cannot access calls or transcripts by guessing a
    URL.
-   Revoked device cannot synchronize events.
-   Malicious or oversized upload cannot exhaust storage or worker
    resources.
-   Webhook URL cannot target localhost, private networks or cloud
    metadata endpoints.
-   Transcript prompt injection cannot reveal prompts, secrets or
    cross-tenant data.
-   Invalid payment signature cannot activate a plan.
-   Duplicate payment callback cannot duplicate entitlements or
    invoices.
-   Export URL is temporary and permission-scoped.
-   Logs contain no passwords, tokens or unnecessary sensitive call
    content.
-   Worker retry does not create duplicate external side effects.
-   A database migration failure does not silently leave the application
    in an inconsistent release state.

## 12.4 Phase Exit Gate

A phase shall not be accepted unless: - All phase requirements are
implemented or explicitly deferred with approval. - Automated tests
pass. - Tenant-isolation and authorization tests pass for the changed
domain. - No unresolved critical/high security issue remains unless
formally risk-accepted. - Database migrations are tested. - Staging
acceptance is complete. - Logs, health checks and alerts exist for new
services/jobs. - Rollback/recovery notes are updated. - Known
limitations and deferred requirements are recorded.

------------------------------------------------------------------------

# 13. Requirement Traceability Matrix

This matrix connects major PRD capabilities to SRS sections and planned
verification.

  ------------------------------------------------------------------------------------
  PRD capability          SRS requirement group   Main verification
  ----------------------- ----------------------- ------------------------------------
  Authentication and      AUTH, ORG, RBAC         Auth, invitation, membership and
  organization onboarding                         tenant tests

  Android device pairing  DEV                     Android/device integration and
  and call sync                                   idempotency tests

  Call Logs               CALL                    API/UI/filter/export/authorization
                                                  tests

  Contacts, leads and     CRM                     Business-rule and workflow tests
  follow-ups                                      

  Opportunities / Closed  DEAL                    State-transition and metric tests
  Deals                                           

  Recording storage       REC                     Upload security, access and
                                                  lifecycle tests

  Transcribe and AI       AI, ASEC                Job, provider, schema and
  report                                          prompt-injection tests

  Reports                 RPT, EXC                Formula fixtures, timezone and
                                                  export tests

  Integrations and API    INT, API                Signature, retry, SSRF and contract
  reference                                       tests

  Subscription and        BILL                    Payment signature, entitlement and
  add-ons                                         idempotency tests

  Invoices                BILL                    Invoice calculation, access and PDF
                                                  tests

  Organization settings   ORG, SET                Validation and audit tests

  Export                  EXP                     Scope, asynchronous processing and
                                                  expiry tests

  Security and privacy    NFR-SEC, NFR-PRIV       Security suite and privacy review

  Deployment and          DEP, NFR-MNT            CI/CD, staging, rollback and
  portability                                     migration drills
  ------------------------------------------------------------------------------------

------------------------------------------------------------------------

# 14. Phased Implementation and Requirement Baseline

The system shall be developed in the following sequence. A phase must
pass its exit criteria before the next phase begins.

  ----------------------------------------------------------------------------
  Phase             Scope              Primary SRS       Exit evidence
                                       groups            
  ----------------- ------------------ ----------------- ---------------------
  Phase 0           Discovery, scope,  Assumptions,      Approved workflows,
                    Android            TBDs, business    metric dictionary,
                    feasibility,       rules             ADRs, feasibility
                    metric                               results
                    definitions,                         
                    architecture                         

  Phase 1           Repository,        DEP, NFR-MNT,     Independent deploys,
                    frontend/backend   NFR-OBS           health checks, CI,
                    skeleton, Docker,                    setup guide
                    CI/CD, Vercel and                    
                    Render staging                       

  Phase 2           Authentication,    AUTH, ORG, RBAC,  Role tests,
                    organizations,     AUD               cross-tenant tests,
                    RBAC, tenancy,                       staging security
                    settings, audit                      review
                    foundation                           

  Phase 3           Android            DEV, CALL         Offline/idempotency
                    enrollment, device                   tests, device revoke,
                    management, call                     call list
                    event sync, Call                     
                    Logs foundation                      

  Phase 4           Contacts, lead     CRM, DEAL         End-to-end
                    status, notes,                       call-to-follow-up and
                    follow-ups,                          deal workflow
                    opportunities                        

  Phase 5           Reports, metric    RPT, EXC, EXP     Approved formulas,
                    calculations,                        fixture tests,
                    exclusions,                          filter/export parity
                    exports                              

  Phase 6           Recording          REC, AI           Private storage,
                    upload/storage,                      access controls,
                    playback,                            durable jobs
                    transcription jobs                   

  Phase 7           AI summaries,      AI, ASEC          Quality evaluation,
                    structured                           schema validation,
                    insights,                            adversarial tests
                    evaluation and                       
                    prompt-injection                     
                    controls                             

  Phase 8           Webhooks, delivery INT, API          Signed event
                    logs, API                            delivery,
                    documentation,                       retry/replay,
                    first selected                       provider acceptance
                    connector                            

  Phase 9           Subscription,      BILL              Verified callbacks,
                    entitlements,                        idempotency, invoice
                    payment, invoice                     tests
                    and add-ons                          

  Phase 10          Production         All NFRs, DEP     Production readiness
                    hardening,                           checklist and
                    privacy/legal                        rollback/restore
                    review, security                     drill
                    testing, launch                      

  Phase 11          Scale and provider NFR-SCL, NFR-MNT  Load evidence, cost
                    migration                            baseline, portability
                    readiness                            test
  ----------------------------------------------------------------------------

------------------------------------------------------------------------

# 15. Open Decisions and TBD Register

The following decisions must be resolved before the relevant
implementation phase. An AI coding agent or developer shall not silently
invent answers.

  -----------------------------------------------------------------------------------
  ID                Decision                      Required by       Owner / approval
  ----------------- ----------------------------- ----------------- -----------------
  TBD-001           Final product name, domain    Phase 1           Product owner
                    and brand assets                                

  TBD-002           Exact target Android devices  Phase 0/3         Product owner +
                    and Android version range                       Android developer

  TBD-003           Whether MVP launches with     Phase 0/3         Product owner +
                    call metadata only, supported                   legal/technical
                    recording, user-uploaded                        review
                    audio, or a combination                         

  TBD-004           Applicable call recording     Phase 0/6         Product owner +
                    notice/consent flow                             legal review

  TBD-005           Initial transcription         Phase 0/7         Product owner
                    languages                                       

  TBD-006           Speech-to-text and LLM        Phase 6/7         Product owner +
                    providers                                       engineering

  TBD-007           Metric formulas for all       Phase 0/5         Product owner
                    Reports and Opportunities                       
                    cards                                           

  TBD-008           Exact definition and scope of Phase 0/5         Product owner
                    Excluded Phone Numbers                          

  TBD-009           Final role-permission matrix  Phase 0/2         Product owner
                    and team hierarchy                              

  TBD-010           Queue provider and            Phase 1/6         Engineering
                    operational plan                                

  TBD-011           Object-storage provider and   Phase 1/6         Engineering +
                    retention/lifecycle policy                      product owner

  TBD-012           Managed PostgreSQL provider,  Phase 1           Engineering
                    plan, backup and recovery                       
                    targets                                         

  TBD-013           Email provider and            Phase 2           Product owner +
                    notification delivery rules                     engineering

  TBD-014           Payment gateway, GST/tax,     Phase 9           Product owner +
                    invoice numbering, refunds                      finance/legal
                    and proration rules                             

  TBD-015           Plan names, prices, quotas,   Phase 9           Product owner
                    add-on rules and grace period                   

  TBD-016           First prebuilt CRM            Phase 8           Product owner
                    integration                                     

  TBD-017           Recording/transcript/export   Phase 0/10        Product owner +
                    retention periods                               legal review

  TBD-018           Performance load profile,     Phase 0/10        Product owner +
                    expected tenant size and                        engineering
                    concurrency                                     

  TBD-019           Availability, RTO and RPO     Phase 10          Product owner +
                    targets                                         engineering

  TBD-020           Supported export formats and  Phase 5           Product owner
                    maximum export size                             

  TBD-021           Whether excluded numbers      Phase 0/5         Product owner
                    affect only reports or also                     
                    logs, AI and exports                            

  TBD-022           Whether employee working      Phase 0/5         Product owner
                    hours are schedule-based or                     
                    activity-derived                                
  -----------------------------------------------------------------------------------

------------------------------------------------------------------------

# 16. Production Acceptance Checklist

Production launch shall require all applicable items below to be
completed and evidenced.

## Product and workflow

-   [ ] P0 workflows approved and implemented.
-   [ ] All visible screen states include loading, empty, error and
    permission-denied behaviour.
-   [ ] Report formulas and business definitions approved.
-   [ ] Android capabilities tested on target devices.
-   [ ] Recording capability limitations are disclosed accurately.

## Security and privacy

-   [ ] Tenant-isolation test suite passes.
-   [ ] Role/resource authorization tests pass.
-   [ ] Secrets scanning and dependency scanning pass.
-   [ ] Upload, webhook SSRF and prompt-injection tests pass.
-   [ ] Recording notice/consent and privacy workflows reviewed.
-   [ ] Retention/deletion policy approved.
-   [ ] Legal review completed for applicable obligations.

## Reliability and operations

-   [ ] Database backup and restore tested.
-   [ ] Object-storage recovery process tested.
-   [ ] Queue retry/dead-letter behaviour tested.
-   [ ] Monitoring and alerts configured.
-   [ ] Incident and rollback procedures documented.
-   [ ] Production environment secrets and domains configured.
-   [ ] Staging-to-production release procedure tested.

## Billing and integrations

-   [ ] Payment signature verification tested.
-   [ ] Duplicate callback idempotency tested.
-   [ ] Invoice calculations and tax rules approved.
-   [ ] Webhook signatures, retries and replay tested.
-   [ ] Integration credentials encrypted and redacted from logs.

------------------------------------------------------------------------

# Appendix A --- Screen Inventory from Supplied References

  ---------------------------------------------------------------------------
  Screen / section        Visible elements from       Requirements
                          supplied reference          
  ----------------------- --------------------------- -----------------------
  Call Logs               Action, date, call type,    CALL, CRM, EXP
                          phone, contact, employee,   
                          duration, source, device,   
                          recording, lead status,     
                          follow-up, notes, deal      
                          status, export, filters,    
                          columns, pagination         

  Transcribe              Instructional workflow,     REC, AI
                          date, employee, phone,      
                          contact, duration, status,  
                          score, transcribe, play,    
                          view                        

  Reports                 Summary, Analysis,          RPT, EXC, EXP
                          Day-wise, Hourly, Monthly,  
                          Never Attended, Not Pickup  
                          by Client, Unique Clients,  
                          Call History; call type     
                          summary; metrics; employee  
                          summary; export             

  Opportunities Closed    Employee/date/deal-status   DEAL
                          filters, key metrics,       
                          status chart, contact list, 
                          calls, duration, last call, 
                          close count, deal status,   
                          close action                

  Integrations            Connection counters,        INT, API
                          Connections, Delivery log,  
                          Developers/API reference,   
                          CRM/automation catalog,     
                          custom webhook              

  Subscription            Current plan, users,        BILL
                          renewal, storage/transcribe 
                          add-on, available plans,    
                          payment history             

  Invoices                Invoice number/date,        BILL
                          subtotal, GST, total,       
                          currency, status, payment   
                          method, PDF action          

  Settings                Organization, change        ORG, SET
                          password, subscription,     
                          invoice, email              
                          notifications; organization 
                          profile fields and working  
                          hours                       
  ---------------------------------------------------------------------------

This appendix captures visible information only. Hidden menus,
undocumented interactions and internal business rules are not inferred
from screenshots.

# Appendix B --- Initial Data Dictionary

The following is a logical starting point, not the final physical
database schema.

  Field                Type / format   Rule
  -------------------- --------------- ----------------------------------------
  `id`                 UUID            Non-guessable public identifier
  `organization_id`    UUID            Required for tenant-owned records
  `created_at`         UTC timestamp   Server generated
  `updated_at`         UTC timestamp   Server generated
  `created_by`         UUID            Actor where applicable
  `phone_original`     String          Preserve source value
  `phone_normalized`   String          E.164 when possible
  `call_type`          Enum            Approved call-event values
  `duration_seconds`   Integer         Non-negative; nullable if unavailable
  `event_uuid`         UUID            Client idempotency identifier
  `status`             Enum            Domain-specific controlled values
  `currency`           ISO 4217 code   Required for monetary amount
  `amount`             Decimal         Never use floating-point for money
  `storage_key`        String          Private object key; never a public URL
  `checksum`           String          File integrity verification
  `timezone`           IANA timezone   Organization-level setting

# Appendix C --- Antigravity / AI Coding Agent Execution Rules

The SRS is the source of truth for implementation. An AI coding agent
shall follow these rules:

1.  Read the SRS, PRD, repository README and existing architecture
    before changing files.
2.  Work only on the currently approved phase and requirements.
3.  Before implementation, list the requirement IDs being addressed,
    files expected to change, assumptions, risks and test plan.
4.  If a requirement is ambiguous or marked TBD, stop and ask for
    clarification rather than inventing a business rule.
5.  Do not implement future-phase features prematurely.
6.  Do not replace established libraries, architecture or conventions
    without an explicit reason and approval.
7.  Implement small, reviewable changes; avoid generating the entire
    platform in one prompt.
8.  Add or update tests with every behaviour change.
9.  Enforce tenant scope and authorization in backend code; never rely
    on frontend hiding.
10. Treat audio, transcripts, uploaded files, webhook payloads and AI
    output as untrusted data.
11. Never place secrets in source code, frontend bundles, screenshots,
    logs or committed `.env` files.
12. Never claim Android call recording works until verified on the
    target device/OS matrix.
13. Run formatting, lint, unit, integration and build checks relevant to
    the change.
14. Update API contracts, migrations, tests and documentation together.
15. Do not silently delete or rewrite existing user data or migrations.
16. Do not mark a phase complete until its exit criteria and acceptance
    tests pass.
17. Deploy to staging before production and report exact deployment
    status; never claim deployment succeeded without confirmation.
18. Summarize changed files, requirement IDs completed, tests run, test
    results, known limitations and next approved task.

------------------------------------------------------------------------

## Document Approval

  Role                 Name   Status             Date
  -------------------- ------ ------------------ ------
  Product Owner        TBD    Pending approval   TBD
  Technical Reviewer   TBD    Pending review     TBD
  QA Reviewer          TBD    Pending review     TBD

**End of SRS v1.0**
