# CallOS — AI-Powered Call Management & Conversation Intelligence Platform

> Working project name (`TBD-001` placeholder): `callos`  
> Phase tracking & governance: [PHASE_STATUS.md](./PHASE_STATUS.md)

## Repository Layout

```text
callos/
├── apps/
│   ├── web/                    # Next.js (App Router) + TypeScript strict frontend
│   └── android/                # Kotlin Android companion app (Phase 3)
├── services/
│   ├── api/                    # Java 21 + Spring Boot 3.x modular monolith (+ worker mode)
│   ├── worker/                 # Worker operational documentation (uses services/api image)
│   └── ai-service/             # Python/FastAPI AI orchestration service (Phase 6/7)
├── packages/
│   └── api-contracts/          # OpenAPI 3.1 contract (`openapi.yaml`)
├── infra/
│   ├── compose/                # Local Docker Compose (`docker-compose.yml`)
│   ├── docker/                 # Portable Dockerfiles (`api.Dockerfile`)
│   └── deployment/             # Render Blueprint & Vercel/Render staging guide
├── docs/                       # PRD, SRS, architecture, ADRs, product & security specs
├── .github/workflows/          # CI pipelines
├── .env.example                # Environment variable placeholders (no secrets)
└── PHASE_STATUS.md             # Current phase, exit gates & next approved step
```

---

## Prerequisites (Local Development)

- **Java 21 LTS** (`java -version`)
- **Apache Maven 3.9+** (or cached wrapper)
- **Python 3.12+** (FastAPI `services/ai-service`)
- **Node.js 22+ / 24+** and **npm 10+**
- **Android SDK 35 + Gradle 8.10.2** (required to compile/test `apps/android`; verified in GitHub Actions `android` job)
- **Docker & Docker Compose** (optional locally for PostgreSQL container; H2 PostgreSQL-compatibility mode runs automated unit/integration tests without Docker)

---

## Local Setup & Verification Commands

### 1. Environment Configuration
Copy `.env.example` to `.env` (never commit `.env` or secrets):
```bash
cp .env.example .env
```

### 2. Local Infrastructure (PostgreSQL)
Start local PostgreSQL via Docker Compose:
```bash
docker compose -f infra/compose/docker-compose.yml up -d postgres
```

### 3. Backend (`services/api`)
Run tests & build (`test` profile uses isolated in-memory PostgreSQL-compatible test DB; `local` profile connects to PostgreSQL):
```bash
cd services/api
mvn verify
mvn spring-boot:run -Dspring-boot.run.profiles=local
```
Phase 1–10 endpoints (`http://localhost:8080`):
- Liveness / Readiness: `GET /actuator/health/liveness`, `GET /actuator/health/readiness`
- API Health / Info: `GET /api/v1/system/health`, `GET /api/v1/system/info`
- Auth & Sessions: `/api/v1/auth/{register,login,refresh,logout,switch-organization,me,password/*}`
- Organizations, Teams, Members & Audit: `/api/v1/organizations/**`, `/api/v1/teams/**`, `/api/v1/members/**`, `/api/v1/invitations/accept`, `/api/v1/audit-logs`
- Devices & Call Events: `/api/v1/devices/{pairing-tokens,pair,sync-status,{id}/revoke}`, `/api/v1/call-events/{sync,export,{id},{id}/amendments,{id}/contact,{id}/lead-status,{id}/notes}`
- CRM & Deals: `/api/v1/contacts/**`, `/api/v1/lead-statuses/**`, `/api/v1/follow-ups/**`, `/api/v1/opportunities/**`
- Reports & Exports (Phase 5): `/api/v1/reports/{summary,call-history,excluded-numbers}`, `GET /api/v1/exports`, `/api/v1/exports/{reports,{id},{id}/download-url,{id}/download,process-pending}`
- Recordings & Transcription (Phase 6): `/api/v1/recordings/{upload-session,quota,{id},{id}/upload,{id}/complete,{id}/playback-url,{id}/stream,{id}/retention,{id}/transcription-jobs,{id}/transcript}`, `/api/v1/transcription-jobs/{,{id},{id}/retry,{id}/cancel,process-pending}`
- AI Call Insights (Phase 7): `/api/v1/recordings/{id}/insights/{,generate,flag,apply-follow-up}`
- Integrations & Webhooks (Phase 8): `/api/v1/integrations/{catalog,,{id},{id}/pause,{id}/resume,{id}/rotate-secret,{id}/test,deliveries,deliveries/{id},deliveries/{id}/replay,deliveries/process-pending}`
- Subscriptions, Billing & GST Invoices (Phase 9): `/api/v1/billing/{subscription,checkout,subscription/cancel,payments,invoices,invoices/{id}/download-url,invoices/{id}/download,webhooks/gateway}`
- Operations & Data Retention (Phase 10): `/api/v1/ops/{diagnostics,retention-policy,retention/sweep}`, authenticated `/actuator/metrics`
- Swagger UI (local/dev only): `http://localhost:8080/swagger-ui.html`

### 4. Frontend (`apps/web`)
Copy `apps/web/.env.example` to `apps/web/.env.local`, install packages, and run checks (includes `/reports`, `/recordings`, `/integrations`, `/billing/*`, and `/settings` Data Retention & Ops workspaces):
```bash
cd apps/web
npm install
npm run lint
npm run typecheck
npm test
npm run build
npm run dev
```
Web app runs on `http://localhost:3000`.

### 5. Android Companion (`apps/android`)
Requires Android SDK Platform 35 and Gradle 8.10.2:
```bash
cd apps/android
gradle testDebugUnitTest
```

### 6. AI Insights Microservice (`services/ai-service`)
FastAPI service providing isolated prompt fencing, strict Pydantic schema validation, and OpenAI / mock LLM adapters (`ADR-012`):
```bash
cd services/ai-service
pip install -r requirements.txt
pytest -v
uvicorn app.main:app --host 0.0.0.0 --port 8001
```

---

## Deployment

See [infra/deployment/README.md](./infra/deployment/README.md) for Vercel (Web) + Render (API/Worker/Postgres) staging configuration, exact CORS origin setup, TLS, and smoke verification.
