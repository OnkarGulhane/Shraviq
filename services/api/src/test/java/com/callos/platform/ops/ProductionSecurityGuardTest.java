package com.callos.platform.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.callos.platform.api.v1.error.RateLimitExceededException;
import com.callos.platform.config.AiProperties;
import com.callos.platform.config.AppProperties;
import com.callos.platform.config.AppProperties.AuthProperties;
import com.callos.platform.config.AppProperties.CorsProperties;
import com.callos.platform.config.AppProperties.EmailProperties;
import com.callos.platform.config.BillingProperties;
import com.callos.platform.config.IntegrationProperties;
import com.callos.platform.config.ProductionReadinessValidator;
import com.callos.platform.config.RateLimitProperties;
import com.callos.platform.config.SecurityProperties;
import com.callos.platform.security.InMemoryRateLimiter;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProductionSecurityGuardTest {

    private static final String STRONG_32_BYTE_SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void rejectsDevPlaceholdersAndWildcardCorsInStagingAndProduction() {
        ProductionReadinessValidator devJwtValidator = validator(
                "production",
                List.of("https://app.example.com"),
                "local-dev-only-secret-change-before-staging-32b",
                STRONG_32_BYTE_SECRET,
                "mock",
                "mock",
                true);

        assertThatThrownBy(devJwtValidator::validateForCurrentEnvironment)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        ProductionReadinessValidator wildcardCorsValidator = validator(
                "staging",
                List.of("*"),
                STRONG_32_BYTE_SECRET,
                STRONG_32_BYTE_SECRET,
                "mock",
                "mock",
                true);

        assertThatThrownBy(wildcardCorsValidator::validateForCurrentEnvironment)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CORS_ALLOWED_ORIGINS");

        ProductionReadinessValidator razorpayPlaceholderValidator = validator(
                "production",
                List.of("https://app.example.com"),
                STRONG_32_BYTE_SECRET,
                STRONG_32_BYTE_SECRET,
                "mock",
                "razorpay",
                true);

        assertThatThrownBy(razorpayPlaceholderValidator::validateForCurrentEnvironment)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RAZORPAY_WEBHOOK_SECRET");
    }

    @Test
    void permitsLocalAndTestEnvironmentsAndValidProductionSecrets() {
        ProductionReadinessValidator localValidator = validator(
                "local",
                List.of("http://localhost:3000"),
                "local-dev-only-secret-change-before-staging-32b",
                "local-dev-integration-secret-key-change-me",
                "mock",
                "mock",
                true);
        localValidator.validateForCurrentEnvironment();

        ProductionReadinessValidator prodValidator = validator(
                "production",
                List.of("https://app.shraviq.example"),
                STRONG_32_BYTE_SECRET,
                STRONG_32_BYTE_SECRET,
                "openai",
                "mock",
                true);
        prodValidator.validateForCurrentEnvironment();
    }

    @Test
    void enforcesSingleNodeRateLimitWindows() {
        InMemoryRateLimiter limiter = new InMemoryRateLimiter();
        limiter.assertAllowed("auth-login", "10.0.0.1", 2, Duration.ofMinutes(1));
        limiter.assertAllowed("auth-login", "10.0.0.1", 2, Duration.ofMinutes(1));
        assertThatThrownBy(() -> limiter.assertAllowed("auth-login", "10.0.0.1", 2, Duration.ofMinutes(1)))
                .isInstanceOf(RateLimitExceededException.class);
        assertThat(limiter).isNotNull();
    }

    private static ProductionReadinessValidator validator(
            String env,
            List<String> corsOrigins,
            String jwtSecret,
            String integrationSecret,
            String aiProvider,
            String billingProvider,
            boolean failOnInsecureDefaults) {
        AppProperties appProps = new AppProperties(
                "callos",
                env,
                "api",
                "0.1.0-SNAPSHOT",
                "v1",
                "https://app.example.com",
                new CorsProperties(corsOrigins),
                new AuthProperties(jwtSecret, 900L, 604800L, "callos_refresh", true, 1800L, 604800L),
                EmailProperties.defaults());
        IntegrationProperties integrationProps = new IntegrationProperties(
                integrationSecret, "2026-12-01", 5, 30, 5000, 10000, false);
        AiProperties aiProps = new AiProperties(
                aiProvider, "http://localhost:8001", "local-dev-ai-internal-token", "", "https://api.openai.com/v1", "gpt-4o-mini");
        BillingProperties billingProps = new BillingProperties(
                billingProvider,
                "",
                "",
                "local-dev-razorpay-webhook-secret",
                "https://api.razorpay.com/v1",
                "Shraviq CallOS Technologies Pvt. Ltd.",
                "27AABCS1429B1ZS",
                "Maharashtra",
                14,
                7,
                1800,
                300);
        return new ProductionReadinessValidator(
                appProps,
                integrationProps,
                aiProps,
                billingProps,
                new SecurityProperties(true, failOnInsecureDefaults),
                new RateLimitProperties("jdbc"));
    }
}
