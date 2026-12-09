package com.callos.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

class CorsConfigTest {

    private final CorsConfig corsConfig = new CorsConfig();

    @Test
    void rejectsWildcardOriginWhenCredentialsAreEnabled() {
        AppProperties properties = new AppProperties(
                "callos",
                "staging",
                "api",
                "0.1.0",
                "v1",
                "https://app.example.com",
                new AppProperties.CorsProperties(List.of("*")),
                AppProperties.AuthProperties.defaults(),
                AppProperties.EmailProperties.defaults());

        assertThatThrownBy(() -> corsConfig.corsConfigurationSource(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Wildcard '*' is prohibited");
    }

    @Test
    void configuresExactOriginListCleanly() {
        AppProperties properties = new AppProperties(
                "callos",
                "staging",
                "api",
                "0.1.0",
                "v1",
                "https://app.example.com",
                new AppProperties.CorsProperties(List.of(" https://app.example.com ")),
                AppProperties.AuthProperties.defaults(),
                AppProperties.EmailProperties.defaults());

        CorsConfigurationSource source = corsConfig.corsConfigurationSource(properties);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/system/health");
        CorsConfiguration config = source.getCorsConfiguration(request);

        assertThat(config).isNotNull();
        assertThat(config.getAllowedOrigins()).containsExactly("https://app.example.com");
        assertThat(config.getAllowCredentials()).isTrue();
        assertThat(config.getExposedHeaders()).contains("X-Correlation-Id");
    }
}
