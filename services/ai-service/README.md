# AI & Conversation Insights Service (`services/ai-service`)

**Status:** Implemented in **Phase 7** (`AI-009`–`AI-017`, `ASEC-001`–`ASEC-008`, `TBD-006`).

## Security & Architecture Controls
- **Internal Only:** Authenticates callers (`services/api`) using shared `X-Internal-Service-Token`; never directly exposed to browsers or Android devices.
- **Prompt-Injection Isolation (`ASEC-001`–`ASEC-005`):** Enforces server-side prompt templates (`callos-insights-v1`), fences untrusted speech transcripts inside `<untrusted_transcript_data>` tags (neutralizing nested tags), runs LLMs with zero tool/DB/shell/network access, validates output strictly via Pydantic v2, and blocks SQL/shell/URL/secret-name leakage.
- **Redacted Logging (`ASEC-008`):** Logs strictly `jobId`, `organizationId`, `recordingId`, provider/model/template metadata, and validation status — never raw transcripts.

## Run Locally & Test
```bash
cd services/ai-service
pytest -q
uvicorn app.main:app --host 0.0.0.0 --port 8001
```
