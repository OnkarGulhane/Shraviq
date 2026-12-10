package com.callos.platform.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strongly typed STT provider configuration bound to {@code app.transcription.*} (TBD-005, TBD-006, ADR-008).
 */
@ConfigurationProperties(prefix = "app.transcription")
public record TranscriptionProperties(
        String provider,
        String defaultLanguage,
        String deepgramApiKey,
        String deepgramBaseUrl,
        String deepgramModel,
        String openaiApiKey,
        String openaiBaseUrl,
        String openaiModel,
        Integer maxRetryAttempts) {

    public TranscriptionProperties {
        provider = (provider == null || provider.isBlank())
                ? "mock"
                : provider.trim().toLowerCase(Locale.ROOT);
        defaultLanguage = (defaultLanguage == null || defaultLanguage.isBlank())
                ? "en"
                : defaultLanguage.trim().toLowerCase(Locale.ROOT);
        deepgramApiKey = (deepgramApiKey == null) ? "" : deepgramApiKey.trim();
        deepgramBaseUrl = (deepgramBaseUrl == null || deepgramBaseUrl.isBlank())
                ? "https://api.deepgram.com/v1"
                : deepgramBaseUrl.trim();
        deepgramModel = (deepgramModel == null || deepgramModel.isBlank())
                ? "nova-2"
                : deepgramModel.trim();
        openaiApiKey = (openaiApiKey == null) ? "" : openaiApiKey.trim();
        openaiBaseUrl = (openaiBaseUrl == null || openaiBaseUrl.isBlank())
                ? "https://api.openai.com/v1"
                : openaiBaseUrl.trim();
        openaiModel = (openaiModel == null || openaiModel.isBlank())
                ? "whisper-1"
                : openaiModel.trim();
        maxRetryAttempts = (maxRetryAttempts == null || maxRetryAttempts <= 0) ? 3 : maxRetryAttempts;
    }

    public static TranscriptionProperties defaults() {
        return new TranscriptionProperties(
                "mock",
                "en",
                "",
                "https://api.deepgram.com/v1",
                "nova-2",
                "",
                "https://api.openai.com/v1",
                "whisper-1",
                3);
    }
}
