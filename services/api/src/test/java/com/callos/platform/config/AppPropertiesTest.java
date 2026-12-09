package com.callos.platform.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AppPropertiesTest {

    @Test
    void appliesSafeDefaultsWhenFieldsAreNullOrBlank() {
        AppProperties properties = new AppProperties(
                " ", "", null, " ", null, null, null, null, null);

        assertThat(properties.name()).isEqualTo("callos");
        assertThat(properties.env()).isEqualTo("local");
        assertThat(properties.mode()).isEqualTo("api");
        assertThat(properties.version()).isEqualTo("0.1.0-SNAPSHOT");
        assertThat(properties.apiVersion()).isEqualTo("v1");
        assertThat(properties.webBaseUrl()).isEqualTo("http://localhost:3000");
        assertThat(properties.cors().allowedOrigins()).containsExactly("http://localhost:3000");
        assertThat(properties.auth().accessTokenTtlSeconds()).isEqualTo(900L);
        assertThat(properties.auth().refreshTokenTtlSeconds()).isEqualTo(604800L);
        assertThat(properties.auth().refreshCookieName()).isEqualTo("callos_refresh");
        assertThat(properties.email().provider()).isEqualTo("mock");
    }

    @Test
    void defensivelyCopiesAllowedOriginsList() {
        List<String> mutable = new ArrayList<>();
        mutable.add("https://app.example.com");

        AppProperties properties = new AppProperties(
                "callos",
                "staging",
                "api",
                "0.2.0",
                "v1",
                "https://app.example.com",
                new AppProperties.CorsProperties(mutable),
                AppProperties.AuthProperties.defaults(),
                AppProperties.EmailProperties.defaults());
        mutable.add("https://mutated.example.com");

        assertThat(properties.cors().allowedOrigins()).containsExactly("https://app.example.com");
    }
}
