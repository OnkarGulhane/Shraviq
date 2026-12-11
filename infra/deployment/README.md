# Staging & Production Deployment Guide (Vercel + Render)

## 1. Frontend Deployment — Vercel (`apps/web`)

1. Import the Git repository into Vercel.
2. Set **Root Directory** to `apps/web`.
3. Configure environment variables per Vercel environment (`Preview`, `Staging`, `Production`):
   - `NEXT_PUBLIC_APP_NAME=CallOS`
   - `NEXT_PUBLIC_APP_ENV=staging` (or `production`)
   - `NEXT_PUBLIC_API_BASE_URL=https://api-staging.<your-domain>`
   - `API_INTERNAL_BASE_URL=https://api-staging.<your-domain>`
4. Configure custom domain (e.g., `staging-app.<your-domain>`). Vercel handles TLS automatically.
5. **Portability constraint (`NFR-MNT-008`):** Keep all core domain logic in `services/api`; do not rely on Vercel-specific serverless runtimes for business workflows.

---

## 2. Backend API & Worker Deployment — Render (`services/api`)

Deploy via Docker (`infra/docker/api.Dockerfile`) or the Blueprint at [render.yaml](./render.yaml):

1. **Managed PostgreSQL:** Provision Render Managed PostgreSQL (`TBD-012`) with automated daily backups enabled.
2. **Spring Boot API (`web` service):**
   - Dockerfile path: `infra/docker/api.Dockerfile`, Docker context: `.`
   - Health check path: `/actuator/health/readiness`
   - Required secrets/env vars (set in Render Dashboard, **never in Git**):
     - `SPRING_PROFILES_ACTIVE=staging`
     - `APP_ENV=staging`
     - `APP_MODE=api`
     - `DATABASE_URL=jdbc:postgresql://<host>:<port>/<db>?sslmode=require`
     - `DB_USER=<db_user>`
     - `DB_PASSWORD=<db_password>`
     - `CORS_ALLOWED_ORIGINS=https://staging-app.<your-domain>` (exact origin list; never `*`)
     - `APP_WEB_BASE_URL=https://staging-app.<your-domain>`, `COOKIE_SECURE=true`
     - `JWT_SECRET=<min-32-byte-random-secret>`, `INTEGRATIONS_SECRET_ENCRYPTION_KEY=<32-byte-aes-key>` (required by `ProductionReadinessValidator` on both `api` and `worker` services)
     - `EMAIL_PROVIDER=resend`, `EMAIL_FROM=<verified-sender>`, `RESEND_API_KEY=<resend-key>`
     - `LOG_FORMAT=json`, `RATE_LIMIT_PROVIDER=jdbc`, `SECURITY_FAIL_ON_INSECURE_DEFAULTS=true`
     - `STORAGE_PROVIDER=r2`, `STORAGE_ENDPOINT=https://<account-id>.r2.cloudflarestorage.com`, `STORAGE_BUCKET=<bucket>`, `STORAGE_REGION=auto`, `STORAGE_ACCESS_KEY`, `STORAGE_SECRET_KEY`, `STORAGE_PATH_STYLE_ACCESS=true` (required on both `api` and `worker` services so `api` reads signed export/recording artifacts stored by `worker`)
     - `TRANSCRIPTION_PROVIDER=deepgram`, `DEEPGRAM_API_KEY`, `AI_INSIGHTS_PROVIDER=openai`, `OPENAI_API_KEY` (or deploy `services/ai-service` separately and set `AI_INSIGHTS_PROVIDER=ai-service`, `AI_SERVICE_BASE_URL`, `AI_INTERNAL_SERVICE_TOKEN`)
     - `BILLING_PROVIDER=razorpay`, `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `BILLING_SELLER_LEGAL_NAME`, `BILLING_SELLER_GSTIN`, `BILLING_SELLER_STATE`
     - `EXPORTS_SCHEDULER_ENABLED=false`, `TRANSCRIPTION_SCHEDULER_ENABLED=false`, `INTEGRATIONS_SCHEDULER_ENABLED=false`, `OPS_RETENTION_SCHEDULER_ENABLED=false` (keep all background schedulers off on `api` replicas)
3. **Background Worker (`worker` service):**
   - Shares `infra/docker/api.Dockerfile` with command override `--app.mode=worker` (which runs export, transcription, webhook, and retention pollers with `EXPORTS_SCHEDULER_ENABLED=true`, `TRANSCRIPTION_SCHEDULER_ENABLED=true`, `INTEGRATIONS_SCHEDULER_ENABLED=true`, `OPS_RETENTION_SCHEDULER_ENABLED=true`). Set the same `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `INTEGRATIONS_SECRET_ENCRYPTION_KEY`, `DATABASE_*`, `STORAGE_*`, and AI/email env vars on `worker` so `ProductionReadinessValidator` and async jobs succeed.
4. **TLS & Custom Domains:** Attach `api-staging.<your-domain>` with enforced HTTPS.

---

## 3. Verification Smoke Checks

After deploying staging:
1. `GET https://api-staging.<your-domain>/actuator/health/liveness` → `{"status":"UP"}`
2. `GET https://api-staging.<your-domain>/actuator/health/readiness` → `{"status":"UP"}`
3. `GET https://api-staging.<your-domain>/api/v1/system/health` → `200 OK` with `X-Correlation-Id` header
4. Open `https://staging-app.<your-domain>` in browser and verify the System Connectivity card reads `UP` over HTTPS without CORS errors.

---

## 4. Phase 10 Operational Runbooks & Security Review
- **Threat Model & Security Review:** [threat-model-and-security-review.md](../../docs/operations/threat-model-and-security-review.md)
- **Production DR, Backups, Alerts, Key Rotation & Release Runbook:** [production-runbook-dr-and-release.md](../../docs/operations/production-runbook-dr-and-release.md)
