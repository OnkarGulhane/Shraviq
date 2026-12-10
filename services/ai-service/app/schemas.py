from __future__ import annotations

from typing import Literal
from pydantic import BaseModel, ConfigDict, Field, field_validator


class TranscriptSegmentInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    startSeconds: float = Field(ge=0)
    endSeconds: float = Field(ge=0)
    speaker: str = Field(min_length=1, max_length=64)
    text: str = Field(min_length=1, max_length=8000)


class InsightExtractionRequest(BaseModel):
    """Tenant-scoped input payload sent exclusively from services/api (AI-017)."""

    model_config = ConfigDict(extra="forbid")

    jobId: str = Field(min_length=1, max_length=64)
    organizationId: str = Field(min_length=1, max_length=64)
    recordingId: str = Field(min_length=1, max_length=64)
    languageCode: str = Field(default="en", min_length=2, max_length=16)
    transcriptText: str = Field(min_length=1, max_length=120000)
    segments: list[TranscriptSegmentInput] = Field(default_factory=list, max_length=2000)


class ExtractedCallInsights(BaseModel):
    """Strict output contract enforced on all LLM/provider completions (ASEC-004, AI-010, AI-011)."""

    model_config = ConfigDict(extra="forbid")

    summary: str = Field(min_length=5, max_length=2000)
    conversationPurpose: str = Field(min_length=3, max_length=200)
    customerIntent: str = Field(min_length=3, max_length=120)
    keyTopics: list[str] = Field(default_factory=list, max_length=10)
    objections: list[str] = Field(default_factory=list, max_length=10)
    commitments: list[str] = Field(default_factory=list, max_length=10)
    suggestedNextSteps: list[str] = Field(default_factory=list, max_length=10)
    score: int = Field(ge=0, le=100)

    @field_validator("keyTopics", "objections", "commitments", "suggestedNextSteps")
    @classmethod
    def sanitize_list_items(cls, items: list[str]) -> list[str]:
        cleaned: list[str] = []
        for item in items:
            stripped = item.strip()
            if stripped:
                cleaned.append(stripped[:240])
        return cleaned


class InsightExtractionResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    status: Literal["COMPLETED"] = "COMPLETED"
    provider: str
    modelVersion: str
    promptTemplateVersion: str
    schemaVersion: str
    insights: ExtractedCallInsights
