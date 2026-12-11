# CallOS (Shraviq) Threat Model & Production Security Review (Phase 10)

**Scope:** `apps/web` (Next.js 15), `services/api` (Spring Boot 3.5.16 API & Worker), `services/ai-service` (Python FastAPI), PostgreSQL 16/17, Cloudflare R2 Private Object Storage, Razorpay Payment Webhooks, Outbound Signed Webhooks, and `apps/android` Companion.  
**References:** PRD §11, §14, §15 (`Phase 10`), SRS §6.4 (`NFR-SEC-001`–`018`), §6.5 (`NFR-PRIV-001`–`007`).

---

## 1. Security Architecture & Trust Boundaries

| Boundary | Assets Protected | Primary Mitigations & Verification |
|---|---|---|
| **Web Client -> API** | Access JWT (in memory), `HttpOnly` refresh cookie, CSRF boundary | Exact-origin `CorsConfig` (`*` throws `IllegalStateException` on startup, `NFR-SEC-007`), `COOKIE_SECURE=true` in staging/prod, Content Security Policy + `X-Frame-Options: DENY` + `nosniff` + `Referrer-Policy: no-referrer` (`next.config.ts` & `SecurityConfig`) |
| **Multi-Tenant Authorization** | Call logs, contacts, deals, recordings, billing, org settings | Every business record scoped by `organization_id` (`DATA-001`); `TenantAccessService` enforces `OWN` / `TEAM` / `ORG` scope + `CALL-016` phone masking; Owner/Admin/Billing RBAC checks (`RolePermissionPolicy`) backed by cross-tenant integration tests (`NFR-SEC-003`, `004`) |
| **Android Companion -> API** | Device sync token (`dev_*`), call logs | Revocable SHA-256 hashed credentials (`TokenCryptoService`), single-use pairing code expiry, revoked device immediate rejection (`BR-004`, `NFR-SEC-018`) |
| **Audio Upload & Private Storage** | Raw call audio, async exports, GST invoice PDFs | `AudioValidationService` (MIME allowlist, magic-byte binary header signature, SHA-256 checksum, max file size, consent attestation, storage entitlement quota), private `StoragePort` (`local` / `r2` / `s3`) path-traversal validator, expiring tokenized download/playback URLs with `Cache-Control: no-store` (`NFR-SEC-010`, `017`) |
| **LLM / Prompt-Injection Boundary** | System prompts, AI keys, CRM state, transcripts | XML delimiter escaping + control character sanitization (`AiInsightSecurityGuard`), `tools=[]` zero-function-calling OpenAI schema (`ASEC-006`), strict Pydantic v2 output validation (`422` on leakage), zero autonomous CRM writes (`NFR-PRIV-005`) |
| **Outbound Webhooks & SSRF** | Internal VPC, cloud metadata (`169.254.169.254`), customer endpoints | `WebhookDestinationValidator` enforces HTTPS-only public hostnames, rejects localhost/private/link-local/CGNAT IPs before DNS & connects with validated host resolution (`INT-013`, `NFR-SEC-011`); AES-256-GCM secret encryption (`WebhookSecretCrypto`); `t=...,v1=...` HMAC-SHA256 signing |
| **Payment Gateway Webhooks** | Subscription activation, GST invoice generation | Checkout redirect never activates entitlements (`BILL-014`); server-side HMAC-SHA256 verification (`X-Razorpay-Signature`) + idempotent `billing_webhook_events` (`provider`, `provider_event_id`) ledger |
| **Multi-Instance Rate Limiting** | Auth login/password reset, device pairing, invitations | `RateLimiterPort` supports `InMemoryRateLimiter` (`memory`, single node) and `JdbcDistributedRateLimiter` (`jdbc`, shared PostgreSQL `rate_limit_counters` row locks) (`TBD-010`, `TBD-018`) |
| **Production Config Guardrails** | `JWT_SECRET`, `INTEGRATIONS_SECRET_ENCRYPTION_KEY`, `CORS_ALLOWED_ORIGINS` | `ProductionReadinessValidator` refuses startup in `staging` / `production` if local dev fallback keys or wildcard `*` CORS origins remain configured (`NFR-SEC-005`) |

---

## 2. CI / Supply-Chain & Automated Security Gates (`NFR-SEC-014`, `015`)
- **Secrets Scanning:** Gitleaks workflow (`ci.yml` `secret-scan` job) + pre-commit config hygiene rules.
- **Vulnerability / SCA Scanning:** Trivy filesystem scan across `pom.xml`, `apps/web/package-lock.json`, `services/ai-service/requirements.txt`, and `infra/docker/api.Dockerfile` (`CRITICAL`/`HIGH` findings reported; `CRITICAL` fails CI).
- **Automated Security & Isolation Regression Suites:** `Phase2`–`Phase10` integration suites + `WebhookDestinationValidatorTest`, `AiInsightSecurityGuardTest`, `BillingAdaptersAndEntitlementsTest`, `ProductionSecurityGuardTest`, `RetentionServiceTest`, `Phase10HardeningAndLoadBenchmarkTest`, and `services/ai-service` pytest injection suite (`6/6`).

---

## 3. Open External Sign-Offs (`NFR-PRIV-007`)
- Formal legal counsel review of calling/recording disclosures (`TBD-004`) and GST CA sign-off (`TBD-014`) remain required prior to advertising regulated legal/tax compliance claims to customers.
