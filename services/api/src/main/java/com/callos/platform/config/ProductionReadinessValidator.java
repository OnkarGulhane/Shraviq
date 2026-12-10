package com.callos.platform.config;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Fails fast during staging/production startup if insecure development fallback secrets,
 * wildcard CORS entries, or unconfigured production credentials remain active (NFR-SEC-005, NFR-SEC-007).
 */
@Component
public class ProductionReadinessValidator implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(ProductionReadinessValidator.class);

    private static final Set<String> RESTRICTED_ENVS = Set.of("staging", "prod", "production");
    private static final List<String> INSECURE_PREFIXES = List.of(
            "local-dev",
            "test-suite",
            "replace_with",
            "change-me",
            "changeme");

    private final AppProperties appProperties;
    private final IntegrationProperties integrationProperties;
    private final AiProperties aiProperties;
    private final BillingProperties billingProperties;
    private final SecurityProperties securityProperties;
    private final RateLimitProperties rateLimitProperties;

    public ProductionReadinessValidator(
            AppProperties appProperties,
            IntegrationProperties integrationProperties,
            AiProperties aiProperties,
            BillingProperties billingProperties,
            SecurityProperties securityProperties,
            RateLimitProperties rateLimitProperties) {
        this.appProperties = appProperties;
        this.integrationProperties = integrationProperties;
        this.aiProperties = aiProperties;
        this.billingProperties = billingProperties;
        this.securityProperties = securityProperties;
        this.rateLimitProperties = rateLimitProperties;
    }

    @Override
    public void afterPropertiesSet() {
        validateForCurrentEnvironment();
    }

    public void validateForCurrentEnvironment() {
        String env = appProperties.env().trim().toLowerCase(Locale.ROOT);
        if (!RESTRICTED_ENVS.contains(env) || !securityProperties.isFailOnInsecureDefaults()) {
            log.info(
                    "Startup configuration ready env={} mode={} rateLimitProvider={}",
                    env,
                    appProperties.mode(),
                    rateLimitProperties.provider());
            return;
        }

        requireStrongSecret("JWT_SECRET", appProperties.auth().jwtSecret(), 32);
        requireStrongSecret(
                "INTEGRATIONS_SECRET_ENCRYPTION_KEY",
                integrationProperties.secretEncryptionKey(),
                16);

        if ("ai-service".equalsIgnoreCase(aiProperties.provider())) {
            requireStrongSecret("AI_INTERNAL_SERVICE_TOKEN", aiProperties.internalServiceToken(), 16);
        }
        if ("razorpay".equalsIgnoreCase(billingProperties.provider())) {
            requireStrongSecret("RAZORPAY_WEBHOOK_SECRET", billingProperties.razorpayWebhookSecret(), 16);
        }

        List<String> origins = appProperties.cors().allowedOrigins();
        if (origins.isEmpty() || origins.stream().anyMatch(o -> o.contains("*"))) {
            throw new IllegalStateException(
                    "Staging/production requires explicit non-wildcard CORS_ALLOWED_ORIGINS.");
        }

        log.info(
                "Production security guardrails verified env={} mode={} rateLimitProvider={} hsts={}",
                env,
                appProperties.mode(),
                rateLimitProperties.provider(),
                securityProperties.isHstsEnabled());
    }

    private static void requireStrongSecret(String name, String value, int minBytes) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " must be configured in staging/production.");
        }
        String lower = value.trim().toLowerCase(Locale.ROOT);
        for (String prefix : INSECURE_PREFIXES) {
            if (lower.startsWith(prefix) || lower.contains("change-before")) {
                throw new IllegalStateException(
                        name + " cannot use a local/dev placeholder value in staging/production.");
            }
        }
        if (value.getBytes(StandardCharsets.UTF_8).length < minBytes) {
            throw new IllegalStateException(
                    name + " must be at least " + minBytes + " bytes in staging/production.");
        }
    }
}
