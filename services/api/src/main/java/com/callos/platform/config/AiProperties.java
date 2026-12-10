package com.callos.platform.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for Phase 7 AI conversation insights extraction ({@code app.ai.*},
 * TBD-006, ADR-008, ADR-012).
 */
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        String provider,
        String aiServiceBaseUrl,
        String internalServiceToken,
        String openaiApiKey,
        String openaiBaseUrl,
        String openaiModel) {

    public AiProperties {
        provider = (provider == null || provider.isBlank())
                ? "mock"
                : provider.trim().toLowerCase(Locale.ROOT);
        aiServiceBaseUrl = (aiServiceBaseUrl == null || aiServiceBaseUrl.isBlank())
                ? "http://localhost:8001"
                : aiServiceBaseUrl.trim();
        internalServiceToken = (internalServiceToken == null || internalServiceToken.isBlank())
                ? "local-dev-ai-internal-token"
                : internalServiceToken.trim();
        openaiApiKey = (openaiApiKey == null) ? "" : openaiApiKey.trim();
        openaiBaseUrl = (openaiBaseUrl == null || openaiBaseUrl.isBlank())
                ? "https://api.openai.com/v1"
                : openaiBaseUrl.trim();
        openaiModel = (openaiModel == null || openaiModel.isBlank())
                ? "gpt-4o-mini"
                : openaiModel.trim();
    }

    public static AiProperties defaults() {
        return new AiProperties(
                "mock",
                "http://localhost:8001",
                "local-dev-ai-internal-token",
                "",
                "https://api.openai.com/v1",
                "gpt-4o-mini");
    }
}
