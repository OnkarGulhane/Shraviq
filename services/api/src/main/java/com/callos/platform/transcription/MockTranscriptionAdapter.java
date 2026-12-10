package com.callos.platform.transcription;

import java.util.List;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Deterministic STT adapter for local development and automated test suites ({@code app.transcription.provider=mock}).
 */
@Component
@ConditionalOnProperty(name = "app.transcription.provider", havingValue = "mock", matchIfMissing = true)
public class MockTranscriptionAdapter implements TranscriptionPort {

    private static final String MODEL_VERSION = "mock-stt-v1";

    @Override
    public String providerName() {
        return "mock";
    }

    @Override
    public TranscriptionOutcome transcribe(TranscriptionCommand command) {
        String lowerName = command.originalFilename() == null
                ? ""
                : command.originalFilename().toLowerCase(Locale.ROOT);
        if (lowerName.contains("novoice") || lowerName.contains("silent")) {
            return new TranscriptionOutcome.NoVoice(MODEL_VERSION);
        }
        if (lowerName.contains("retryfail")) {
            return new TranscriptionOutcome.Failed(
                    "PROVIDER_TIMEOUT", "Simulated transient STT timeout", true);
        }
        if (lowerName.contains("hardfail")) {
            return new TranscriptionOutcome.Failed(
                    "UNSUPPORTED_AUDIO_STREAM", "Simulated non-retryable audio decode error", false);
        }

        String lang = (command.languageCode() == null || command.languageCode().isBlank())
                ? "en"
                : command.languageCode();
        List<TranscriptSegment> segments = List.of(
                new TranscriptSegment(
                        0.0,
                        4.5,
                        "Rep",
                        "Hello, calling from Shraviq regarding your sales workflow demo."),
                new TranscriptSegment(
                        4.6,
                        10.2,
                        "Client",
                        "Hi, yes please share pricing details and next steps on WhatsApp or email."),
                new TranscriptSegment(
                        10.3,
                        15.0,
                        "Rep",
                        "Sure, I will send the proposal today and schedule a follow-up for tomorrow."));

        String fullText = segments.stream()
                .map(s -> s.speaker() + ": " + s.text())
                .reduce((a, b) -> a + "\n" + b)
                .orElse("");

        return new TranscriptionOutcome.Completed(fullText, segments, lang, MODEL_VERSION, 0.95);
    }
}
