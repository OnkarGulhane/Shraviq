package com.callos.platform.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strongly typed application configuration bound to the {@code app.*} prefix.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String name,
        String env,
        String mode,
        String version,
        String apiVersion,
        String webBaseUrl,
        CorsProperties cors,
        AuthProperties auth,
        EmailProperties email) {

    public AppProperties {
        name = (name == null || name.isBlank()) ? "callos" : name;
        env = (env == null || env.isBlank()) ? "local" : env;
        mode = (mode == null || mode.isBlank()) ? "api" : mode;
        version = (version == null || version.isBlank()) ? "0.1.0-SNAPSHOT" : version;
        apiVersion = (apiVersion == null || apiVersion.isBlank()) ? "v1" : apiVersion;
        webBaseUrl = (webBaseUrl == null || webBaseUrl.isBlank()) ? "http://localhost:3000" : webBaseUrl;
        cors = (cors == null) ? new CorsProperties(List.of("http://localhost:3000")) : cors;
        auth = (auth == null) ? AuthProperties.defaults() : auth;
        email = (email == null) ? EmailProperties.defaults() : email;
    }

    public record CorsProperties(List<String> allowedOrigins) {
        public CorsProperties {
            allowedOrigins = (allowedOrigins == null) ? List.of() : List.copyOf(allowedOrigins);
        }
    }

    public record AuthProperties(
            String jwtSecret,
            long accessTokenTtlSeconds,
            long refreshTokenTtlSeconds,
            String refreshCookieName,
            boolean cookieSecure,
            long passwordResetTtlSeconds,
            long invitationTtlSeconds) {

        public AuthProperties {
            jwtSecret = (jwtSecret == null) ? "" : jwtSecret;
            accessTokenTtlSeconds = accessTokenTtlSeconds <= 0 ? 900L : accessTokenTtlSeconds;
            refreshTokenTtlSeconds = refreshTokenTtlSeconds <= 0 ? 604800L : refreshTokenTtlSeconds;
            refreshCookieName = (refreshCookieName == null || refreshCookieName.isBlank())
                    ? "callos_refresh"
                    : refreshCookieName;
            passwordResetTtlSeconds = passwordResetTtlSeconds <= 0 ? 1800L : passwordResetTtlSeconds;
            invitationTtlSeconds = invitationTtlSeconds <= 0 ? 604800L : invitationTtlSeconds;
        }

        public static AuthProperties defaults() {
            return new AuthProperties("", 900L, 604800L, "callos_refresh", true, 1800L, 604800L);
        }
    }

    public record EmailProperties(
            String provider,
            String fromAddress,
            String resendApiKey,
            String resendBaseUrl) {

        public EmailProperties {
            provider = (provider == null || provider.isBlank()) ? "mock" : provider;
            fromAddress = (fromAddress == null || fromAddress.isBlank()) ? "noreply@callos.local" : fromAddress;
            resendApiKey = (resendApiKey == null) ? "" : resendApiKey;
            resendBaseUrl = (resendBaseUrl == null || resendBaseUrl.isBlank())
                    ? "https://api.resend.com"
                    : resendBaseUrl;
        }

        public static EmailProperties defaults() {
            return new EmailProperties("mock", "noreply@callos.local", "", "https://api.resend.com");
        }
    }
}
