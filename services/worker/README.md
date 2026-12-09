# Background Worker (`services/worker`)

**Status:** Uses the portable Docker image built from `infra/docker/api.Dockerfile` (`services/api` modular monolith) launched with `--app.mode=worker` (`DEP-002`).

Dedicated async job handlers (exports, signed webhook deliveries, transcription orchestration, retention cleanup) will be registered under `com.callos.platform.worker` in Phases 3–8.
