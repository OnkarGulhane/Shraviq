package com.callos.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for Phase 8 webhooks, secret encryption, and worker delivery
 * ({@code app.integrations.*}, INT-001..015, ADR-013).
 */
@ConfigurationProperties(prefix = "app.integrations")
public record IntegrationProperties(
        String secretEncryptionKey,
        String schemaVersion,
        int maxRetryAttempts,
        int baseBackoffSeconds,
        int connectTimeoutMillis,
        int requestTimeoutMillis,
        boolean schedulerEnabled) {

    public IntegrationProperties {
        secretEncryptionKey = (secretEncryptionKey == null || secretEncryptionKey.isBlank())
                ? "local-dev-integration-secret-key-change-me"
                : secretEncryptionKey.trim();
        schemaVersion = (schemaVersion == null || schemaVersion.isBlank())
                ? "2026-12-01"
                : schemaVersion.trim();
        maxRetryAttempts = maxRetryAttempts <= 0 ? 5 : Math.min(maxRetryAttempts, 10);
        baseBackoffSeconds = baseBackoffSeconds <= 0 ? 30 : Math.min(baseBackoffSeconds, 3600);
        connectTimeoutMillis = connectTimeoutMillis <= 0 ? 5000 : connectTimeoutMillis;
        requestTimeoutMillis = requestTimeoutMillis <= 0 ? 10000 : requestTimeoutMillis;
    }

    public static IntegrationProperties defaults() {
        return new IntegrationProperties(
                "local-dev-integration-secret-key-change-me",
                "2026-12-01",
                5,
                30,
                5000,
                10000,
                false);
    }
}
