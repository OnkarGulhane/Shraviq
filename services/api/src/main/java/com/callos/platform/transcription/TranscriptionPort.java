package com.callos.platform.transcription;

import java.util.List;
import java.util.UUID;

/**
 * Vendor-neutral Speech-to-Text adapter interface (ADR-008, TBD-006).
 */
public interface TranscriptionPort {

    String providerName();

    TranscriptionOutcome transcribe(TranscriptionCommand command);

    record TranscriptionCommand(
            UUID jobId,
            UUID recordingId,
            byte[] audioBytes,
            String contentType,
            String originalFilename,
            String languageCode) {}

    record TranscriptSegment(
            double startSeconds,
            double endSeconds,
            String speaker,
            String text) {}

    sealed interface TranscriptionOutcome
            permits TranscriptionOutcome.Completed,
                    TranscriptionOutcome.NoVoice,
                    TranscriptionOutcome.Failed {

        record Completed(
                String transcriptText,
                List<TranscriptSegment> segments,
                String detectedLanguage,
                String modelVersion,
                double confidenceScore)
                implements TranscriptionOutcome {}

        record NoVoice(String modelVersion) implements TranscriptionOutcome {}

        record Failed(String category, String safeMessage, boolean retryable)
                implements TranscriptionOutcome {}
    }

    static TranscriptionOutcome.Failed httpFailureOutcome(String vendorLabel, int status) {
        if (status == 429 || status >= 500) {
            return new TranscriptionOutcome.Failed(
                    "PROVIDER_UNAVAILABLE",
                    vendorLabel + " temporarily unavailable (HTTP " + status + ")",
                    true);
        }
        return new TranscriptionOutcome.Failed(
                "PROVIDER_REJECTED_AUDIO",
                vendorLabel + " rejected audio input (HTTP " + status + ")",
                false);
    }
}
