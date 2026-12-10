package com.callos.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Selects single-node in-memory vs multi-node JDBC distributed rate limiting (TBD-010, TBD-018).
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(String provider) {

    public RateLimitProperties {
        provider = (provider == null || provider.isBlank()) ? "memory" : provider.trim().toLowerCase();
    }
}
