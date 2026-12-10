from __future__ import annotations

import hmac
import json
import logging
import os
from typing import Annotated

from fastapi import Depends, FastAPI, Header, HTTPException, status

from .providers import (
    InsightsProvider,
    InsightsProviderError,
    SchemaValidationFailure,
    build_provider_from_env,
)
from .schemas import InsightExtractionRequest, InsightExtractionResponse
from .security import PROMPT_TEMPLATE_VERSION, SCHEMA_VERSION

logging.basicConfig(level=logging.INFO, format="%(message)s")
logger = logging.getLogger("callos.ai_service")


def get_expected_internal_token() -> str:
    return os.getenv("AI_INTERNAL_SERVICE_TOKEN", "local-dev-ai-internal-token").strip()


def require_internal_service_token(
    x_internal_service_token: Annotated[str | None, Header()] = None,
) -> None:
    expected = get_expected_internal_token()
    if (
        not x_internal_service_token
        or not hmac.compare_digest(x_internal_service_token.strip(), expected)
    ):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail={"code": "INVALID_INTERNAL_TOKEN", "message": "Unauthorized AI service caller"},
        )


def create_app(provider: InsightsProvider | None = None) -> FastAPI:
    app = FastAPI(
        title="CallOS AI Insights Microservice",
        version="0.7.0-phase7",
        docs_url=None,
        redoc_url=None,
    )
    active_provider = provider or build_provider_from_env()

    @app.get("/health")
    def health() -> dict[str, str]:
        return {
            "status": "UP",
            "service": "callos-ai-service",
            "provider": active_provider.provider_name,
            "modelVersion": active_provider.model_version,
            "promptTemplateVersion": PROMPT_TEMPLATE_VERSION,
        }

    @app.post(
        "/internal/v1/insights/extract",
        response_model=InsightExtractionResponse,
        dependencies=[Depends(require_internal_service_token)],
    )
    def extract_insights(request: InsightExtractionRequest) -> InsightExtractionResponse:
        try:
            insights = active_provider.extract(request)
            _log_audit(
                request=request,
                provider=active_provider.provider_name,
                model_version=active_provider.model_version,
                outcome="VALIDATED",
            )
            return InsightExtractionResponse(
                provider=active_provider.provider_name,
                modelVersion=active_provider.model_version,
                promptTemplateVersion=PROMPT_TEMPLATE_VERSION,
                schemaVersion=SCHEMA_VERSION,
                insights=insights,
            )
        except SchemaValidationFailure as exc:
            _log_audit(
                request=request,
                provider=active_provider.provider_name,
                model_version=active_provider.model_version,
                outcome="SCHEMA_VALIDATION_FAILED",
            )
            raise HTTPException(
                status_code=422,
                detail={
                    "code": "AI_SCHEMA_VALIDATION_FAILED",
                    "message": "AI output did not pass strict schema or security policy validation",
                },
            ) from exc
        except InsightsProviderError as exc:
            _log_audit(
                request=request,
                provider=active_provider.provider_name,
                model_version=active_provider.model_version,
                outcome="PROVIDER_ERROR",
            )
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail={
                    "code": "AI_PROVIDER_UNAVAILABLE",
                    "message": "Upstream LLM provider request failed safely",
                },
            ) from exc

    return app


def _log_audit(
    request: InsightExtractionRequest,
    provider: str,
    model_version: str,
    outcome: str,
) -> None:
    """Logs strictly metadata identifiers without logging raw transcript text (ASEC-008)."""
    logger.info(
        json.dumps(
            {
                "event": "ai_insight_extraction",
                "jobId": request.jobId,
                "organizationId": request.organizationId,
                "recordingId": request.recordingId,
                "provider": provider,
                "modelVersion": model_version,
                "promptTemplateVersion": PROMPT_TEMPLATE_VERSION,
                "schemaVersion": SCHEMA_VERSION,
                "validationOutcome": outcome,
            }
        )
    )


app = create_app()
