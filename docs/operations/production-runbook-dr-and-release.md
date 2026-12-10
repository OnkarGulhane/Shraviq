# CallOS (Shraviq) Production Runbook — DR, Backups, Alerts, Key Rotation & Release

**Targets (`TBD-018`, `TBD-019`):**
- **Availability Target:** `99.5%` monthly uptime (stateless API + worker behind Render health probes)
- **RPO (`Recovery Point Objective`):** `<= 24 hours` (daily automated Render Managed PostgreSQL snapshots + PITR where tier supports)
- **RTO (`Recovery Time Objective`):** `<= 4 hours` (container redeploy + DB restore + R2 bucket verification)
- **Launch Load Profile:** `100` active orgs, `~1,500` users, `50,000` calls/day, `~100 RPS` sustained / `250 RPS` peak (`API Read P95 <= 500 ms`, `Report Summary P95 <= 2,000 ms`)

---

## 1. Monitoring & Alerting Playbook (PRD §17.2, `NFR-OBS-003`–`004`)

| Signal / Endpoint | Warning / Critical Threshold | Owner | Immediate Action |
|---|---|---|---|
| `GET /actuator/health/readiness` or `/api/v1/system/health` | Non-200 for `>= 2 min` | Backend On-Call | Check Render service logs (filter `correlationId`), inspect PostgreSQL pool / connection health (`DB_POOL_MAX_SIZE`), verify DB credentials & network reachability. |
| API 5xx Error Rate / Latency (`P95 > 500 ms` reads) | `5xx > 1%` for `5 min` or `P95 > 800 ms` | Backend On-Call | Inspect slow query logs / Hikari exhaustion, confirm `EXPLAIN` plans on `V10` composite indexes, check external STT/LLM timeouts. |
| Worker Queue Backlog (`GET /api/v1/ops/diagnostics`) | `queued > 100` or oldest queued age `> 15 min` | Platform Ops | Verify `callos-worker` replica is running (`--app.mode=worker`), inspect `export_jobs` / `transcription_jobs` / `webhook_deliveries` error categories. |
| Webhook Dead-Letter Spike | `deadLetter > 10/hr` | Integrations Owner | Check target endpoint DNS/TLS outage in `/integrations` Delivery Log; once destination recovers, trigger selective replay. |
| Billing / Payment Webhook Failures | Any signature failure spike or `PAST_DUE` mismatch | Billing Owner | Verify `RAZORPAY_WEBHOOK_SECRET` rotation state and inspect `billing_webhook_events` (`signature_verified=false`) by `provider_event_id`. |
| Retention Sweep Errors | Scheduled sweep failure or `R2` delete errors | Platform Ops | Check Cloudflare R2 credentials/quotas and inspect `retention_purge_runs` + correlation-ID logs; `LEGAL_HOLD` and invoices remain protected. |

---

## 2. Database Backup & Restore Drill (`NFR-REL-005`, `RPO <= 24h`, `RTO <= 4h`)
1. **Backup Schedule:**
   - Render Managed PostgreSQL automated daily physical/logical snapshots retained minimum `7–30` days (enable PITR on Standard+ PostgreSQL tiers).
   - Export critical configuration values (excluding secrets) in Git (`render.yaml`, `.env.example`, Flyway `V1`–`V10`).
2. **Monthly Restore Drill SOP (`< 4h` RTO validation):**
   1. Provision an isolated scratch PostgreSQL instance from the latest snapshot (`pg_restore` or Render "Restore to new database").
   2. Verify schema version parity: `SELECT version, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;` (`10` applied migrations through `V10`).
   3. Spot-check row counts and referential invariants (`organizations`, `call_events`, `recordings`, `billing_invoices`, `retention_purge_runs`).
   4. Point a temporary staging API container at the restored DB with `READ_ONLY` / staging bucket keys and run `GET /api/v1/system/health` + smoke login + report query (`P95 < 2s`).
   5. Record drill date, elapsed RTO, snapshot timestamp (RPO verified), and operator sign-off in release logs; decommission scratch DB.

---

## 3. Object Storage (`Cloudflare R2`) Retention & Recovery (`NFR-PRIV-004`, PRD Phase 10)
1. Enable **Object Versioning** (minimum `30` days noncurrent expiration) on the production private R2 bucket to protect against accidental misconfigured purge rules during `RTO <= 4h` recovery.
2. Disable public bucket URLs/ACL (`Block Public Access` ON); all reads use short-lived backend-authorized tokens (`EXPORT`/`PLAYBACK`/`INVOICE` URL TTL `<= 300s`).
3. Keep `LEGAL_HOLD` recordings exempt in both `RecordingService` and `RetentionSweepService`, and keep `billing_invoices` GST PDFs exempt from automated purge for `8` years.

---

## 4. Incident Response & Rollback Procedure (`NFR-REL-006`)
1. **Triage:** Capture failing `X-Correlation-Id` from browser/mobile error banner or API response (`ApiErrorResponse.correlationId`). Search structured JSON logs by `correlationId` across `api`, `worker`, and `ai-service`.
2. **Mitigate / Rollback Application:**
   - Roll back Render web & worker deploys to previous known-good immutable image/release tag, OR roll back Vercel frontend deployment cleanly in Vercel Dashboard.
   - Because Flyway migrations (`V1`–`V10`) are additive/forward-compatible (`ALTER TABLE ADD COLUMN` / `CREATE TABLE` / `CREATE INDEX`), rolling back app binaries to N-1 remains schema-safe when forward-only SQL rules are respected.
3. **Database Rollback Rule:** Never run destructive `DROP` scripts in production; if a bad release introduces corrupt writes, restore PostgreSQL snapshot into a clean DB and replay post-snapshot audit/sync deltas (`client_event_uuid` & `webhook_events` are idempotent).

---

## 5. Secret & Key Rotation SOP
Rotate secrets in Render Dashboard (`sync: false`, zero Git commits) with rolling overlap where possible:
1. **`JWT_SECRET`:** Generate new `>= 64`-byte random hex/base64 secret, update Render env on `api`, redeploy (users silently refresh/re-authenticate cleanly on next 401/refresh).
2. **`INTEGRATIONS_SECRET_ENCRYPTION_KEY`:** Keep key stable or schedule dual-key re-encryption job across `integrations.webhook_secret_encrypted` before retiring old key; rotate individual webhook HMAC secrets via `POST /api/v1/integrations/{id}/rotate-secret`.
3. **`RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` / `RAZORPAY_WEBHOOK_SECRET`:** Create new webhook secret in Razorpay Dashboard, update `RAZORPAY_WEBHOOK_SECRET` on `api`, redeploy within active maintenance window.
4. **`STORAGE_ACCESS_KEY` / `DEEPGRAM_API_KEY` / `OPENAI_API_KEY` / `AI_INTERNAL_SERVICE_TOKEN`:** Update both `callos-api` and `callos-worker` (and `callos-ai-service` for internal token), then revoke old key after health check passes.

---

## 6. Production Cutover Checklist (PRD §14 & §16.3, `TBD-001`)
- [ ] Replace `TBD-001` placeholder domains (`CORS_ALLOWED_ORIGINS`, `APP_WEB_BASE_URL`, `NEXT_PUBLIC_API_BASE_URL`) with final branded TLS domains.
- [ ] Verify `APP_ENV=production`, `COOKIE_SECURE=true`, `LOG_FORMAT=json`, `RATE_LIMIT_PROVIDER=jdbc`, `STORAGE_PROVIDER=r2`, `BILLING_PROVIDER=razorpay`.
- [ ] Verify CI (`backend`, `frontend`, `ai-service`, `android`, `docker-build`, `secret-scan`, `security-scan`) is green on release commit/tag.
- [ ] Confirm DB backup & restore drill + external legal/GST sign-off recorded prior to customer GA announcements (`NFR-PRIV-007`).
