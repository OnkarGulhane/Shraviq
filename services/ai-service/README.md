# AI & Media Processing Service (`services/ai-service`)

**Status:** Scheduled for **Phases 6–7** (`AI-001`–`AI-017`, `ASEC-001`–`ASEC-008`).

Planned architecture:
- Internal Python + FastAPI service (not directly exposed to Web or Android)
- English initial language (`TBD-005`)
- STT and LLM provider adapters with strict Pydantic output validation and prompt-injection isolation
