# Background Worker (`services/worker`)

**Status:** Implemented across Phases 1–10 using the portable Docker image built from `infra/docker/api.Dockerfile` (`services/api` modular monolith) launched with `--app.mode=worker` (`DEP-002`).

## Registered Runtime & Poll Processors
- `com.callos.platform.worker.WorkerModeRunner` — logs and activates worker runtime mode (`--app.mode=worker`).
- `com.callos.platform.exports.ExportWorkerProcessor` — claims queued `export_jobs` via `FOR UPDATE SKIP LOCKED` and expires stale downloads.
- `com.callos.platform.transcription.TranscriptionWorkerProcessor` — claims queued `transcription_jobs` via `FOR UPDATE SKIP LOCKED` and triggers Phase 7 AI insight extraction.
- `com.callos.platform.integrations.WebhookWorkerProcessor` — claims due `webhook_deliveries` via `FOR UPDATE SKIP LOCKED` with bounded exponential backoff retries.
- `com.callos.platform.ops.RetentionWorkerProcessor` — runs nightly scheduled retention sweeps (`app.ops.retention-cron`) preserving `LEGAL_HOLD` recordings and statutory GST invoices.
