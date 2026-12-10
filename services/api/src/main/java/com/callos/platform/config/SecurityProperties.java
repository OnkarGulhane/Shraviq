package com.callos.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Production security header and startup guardrail toggles (NFR-SEC-001, NFR-SEC-005, NFR-SEC-009).
 */
@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(
        Boolean hstsEnabled,
        Boolean failOnInsecureDefaults) {

    public SecurityProperties {
        hstsEnabled = hstsEnabled != null && hstsEnabled;
        failOnInsecureDefaults = failOnInsecureDefaults == null || failOnInsecureDefaults;
    }

    public boolean isHstsEnabled() {
        return Boolean.TRUE.equals(hstsEnabled);
    }

    public boolean isFailOnInsecureDefaults() {
        return Boolean.TRUE.equals(failOnInsecureDefaults);
    }
}
