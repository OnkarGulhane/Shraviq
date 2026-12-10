package com.callos.platform.ai;

import com.callos.platform.transcription.TranscriptionPort.TranscriptSegment;
import java.util.List;
import java.util.UUID;

/**
 * Vendor-neutral interface for Phase 7 AI conversation insight extraction (TBD-006, ADR-008, ADR-012).
 */
public interface CallInsightsPort {

    String providerName();

    InsightsOutcome extract(ExtractCommand command);

    record ExtractCommand(
            UUID jobId,
            UUID organizationId,
            UUID recordingId,
            String languageCode,
            String transcriptText,
            List<TranscriptSegment> segments) {}

    record ExtractedInsights(
            String summary,
            String conversationPurpose,
            String customerIntent,
            List<String> keyTopics,
            List<String> objections,
            List<String> commitments,
            List<String> suggestedNextSteps,
            int score) {}

    sealed interface InsightsOutcome
            permits InsightsOutcome.Completed, InsightsOutcome.Failed {

        record Completed(
                ExtractedInsights insights,
                String provider,
                String modelVersion,
                String promptTemplateVersion,
                String schemaVersion)
                implements InsightsOutcome {}

        record Failed(String category, String safeMessage, boolean retryable)
                implements InsightsOutcome {}
    }
}
