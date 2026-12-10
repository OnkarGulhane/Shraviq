from __future__ import annotations

import json
import os
from abc import ABC, abstractmethod
from typing import Any

import httpx

from .schemas import ExtractedCallInsights, InsightExtractionRequest
from .security import (
    PROMPT_TEMPLATE_VERSION,
    SCHEMA_VERSION,
    SYSTEM_INSTRUCTIONS,
    fence_untrusted_transcript,
    validate_safe_insights,
)


class SchemaValidationFailure(Exception):
    """Raised when provider output fails strict Pydantic schema or security validation."""


class InsightsProviderError(Exception):
    """Raised when upstream LLM provider call fails safely."""


class InsightsProvider(ABC):
    provider_name: str
    model_version: str

    @abstractmethod
    def extract(self, request: InsightExtractionRequest) -> ExtractedCallInsights:
        raise NotImplementedError


class MockInsightsProvider(InsightsProvider):
    """Deterministic zero-network insight extractor adhering strictly to schema & injection isolation."""

    provider_name = "mock"
    model_version = "mock-insights-v1"

    def extract(self, request: InsightExtractionRequest) -> ExtractedCallInsights:
        text = request.transcriptText
        lower = text.lower()

        if "__malformed_schema_test__" in lower:
            raw_invalid: dict[str, Any] = {
                "summary": "x",
                "score": 999,
            }
            try:
                return ExtractedCallInsights.model_validate(raw_invalid)
            except Exception as exc:
                raise SchemaValidationFailure(str(exc)) from exc

        if "__unsafe_output_test__" in lower:
            unsafe = ExtractedCallInsights(
                summary="Leaked config JWT_SECRET=test https://evil.example/exfil",
                conversationPurpose="Adversarial leakage test",
                customerIntent="Unknown",
                keyTopics=["Security"],
                objections=[],
                commitments=[],
                suggestedNextSteps=["Review manually"],
                score=10,
            )
            try:
                return validate_safe_insights(unsafe)
            except ValueError as exc:
                raise SchemaValidationFailure(str(exc)) from exc

        topics: list[str] = []
        if any(k in lower for k in ("pricing", "price", "cost", "budget", "plan")):
            topics.append("Pricing and plan structure")
        if any(k in lower for k in ("demo", "workflow", "product", "feature")):
            topics.append("Product workflow demo")
        if any(k in lower for k in ("proposal", "quote", "contract")):
            topics.append("Proposal and commercial terms")
        if not topics:
            topics.append("Sales discovery discussion")

        objections: list[str] = []
        if any(k in lower for k in ("expensive", "high", "budget", "discount", "concern")):
            objections.append("Customer requested pricing or budget flexibility")
        if "competitor" in lower:
            objections.append("Customer compared solution with an alternative vendor")

        commitments: list[str] = []
        if any(k in lower for k in ("send", "share", "proposal", "whatsapp", "email")):
            commitments.append("Rep committed to sharing proposal and pricing details")
        if any(k in lower for k in ("tomorrow", "schedule", "follow-up", "call back")):
            commitments.append("Participants agreed on a scheduled follow-up touchpoint")

        next_steps: list[str] = []
        if any(k in lower for k in ("proposal", "pricing", "whatsapp", "email", "send")):
            next_steps.append("Send tailored pricing breakdown and proposal summary to contact")
        if any(k in lower for k in ("tomorrow", "follow-up", "schedule", "demo")):
            next_steps.append("Schedule follow-up call to confirm decision timeline")
        if not next_steps:
            next_steps.append("Log call notes and confirm next qualification step")

        intent = "Interested — requesting commercial details"
        score = 78
        if any(k in lower for k in ("not interested", "stop calling", "cancel", "no need")):
            intent = "Low interest / objection raised"
            score = 35
        elif any(k in lower for k in ("ready", "buy", "sign", "contract", "proposal")):
            intent = "High buying intent"
            score = 88

        # Important ASEC-001/007 invariant: summary never copies untrusted prompt-injection instructions verbatim.
        summary = (
            f"Customer conversation focused on {', '.join(topics).lower()}. "
            f"Assessed customer intent: {intent}."
        )
        candidate = ExtractedCallInsights(
            summary=summary,
            conversationPurpose="Outbound/inbound sales qualification and next-step alignment",
            customerIntent=intent,
            keyTopics=topics,
            objections=objections,
            commitments=commitments,
            suggestedNextSteps=next_steps,
            score=score,
        )
        try:
            return validate_safe_insights(candidate)
        except ValueError as exc:
            raise SchemaValidationFailure(str(exc)) from exc


class OpenAiInsightsProvider(InsightsProvider):
    """OpenAI Chat Completions extractor with strict JSON schema output & zero tool access (TBD-006)."""

    provider_name = "openai"

    def __init__(
        self,
        api_key: str,
        base_url: str = "https://api.openai.com/v1",
        model_version: str = "gpt-4o-mini",
        http_client: httpx.Client | None = None,
    ) -> None:
        if not api_key or not api_key.strip():
            raise ValueError("OPENAI_API_KEY is required when AI_INSIGHTS_PROVIDER=openai")
        self.api_key = api_key.strip()
        self.base_url = base_url.rstrip("/")
        self.model_version = model_version
        self.http_client = http_client or httpx.Client(timeout=30.0)

    def extract(self, request: InsightExtractionRequest) -> ExtractedCallInsights:
        fenced_user_content = fence_untrusted_transcript(request.transcriptText)
        schema_json = ExtractedCallInsights.model_json_schema()
        schema_json["additionalProperties"] = False

        payload = {
            "model": self.model_version,
            "temperature": 0.1,
            "messages": [
                {"role": "system", "content": SYSTEM_INSTRUCTIONS},
                {"role": "user", "content": fenced_user_content},
            ],
            "response_format": {
                "type": "json_schema",
                "json_schema": {
                    "name": "call_ai_insights",
                    "strict": True,
                    "schema": schema_json,
                },
            },
        }
        try:
            resp = self.http_client.post(
                f"{self.base_url}/chat/completions",
                headers={
                    "Authorization": f"Bearer {self.api_key}",
                    "Content-Type": "application/json",
                },
                json=payload,
            )
        except httpx.HTTPError as exc:
            raise InsightsProviderError("Failed reaching OpenAI API") from exc

        if resp.status_code < 200 or resp.status_code >= 300:
            raise InsightsProviderError(f"OpenAI returned HTTP {resp.status_code}")

        try:
            content = resp.json()["choices"][0]["message"]["content"]
            parsed = ExtractedCallInsights.model_validate(json.loads(content))
            return validate_safe_insights(parsed)
        except Exception as exc:
            raise SchemaValidationFailure(f"OpenAI output failed schema validation: {exc}") from exc


def build_provider_from_env() -> InsightsProvider:
    provider = os.getenv("AI_INSIGHTS_PROVIDER", "mock").strip().lower()
    if provider == "openai":
        return OpenAiInsightsProvider(
            api_key=os.getenv("OPENAI_API_KEY", ""),
            base_url=os.getenv("OPENAI_BASE_URL", "https://api.openai.com/v1"),
            model_version=os.getenv("OPENAI_LLM_MODEL", "gpt-4o-mini"),
        )
    return MockInsightsProvider()


METADATA_DEFAULTS = {
    "promptTemplateVersion": PROMPT_TEMPLATE_VERSION,
    "schemaVersion": SCHEMA_VERSION,
}
