package com.callos.platform.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StoragePropertiesTest {

    @Test
    void appliesSafeDefaultsAndNormalizesProviderAndFields() {
        StorageProperties defaults = StorageProperties.defaults();
        assertThat(defaults.provider()).isEqualTo("local");
        assertThat(defaults.region()).isEqualTo("auto");
        assertThat(defaults.usePathStyleAccess()).isTrue();

        StorageProperties normalized = new StorageProperties(
                "  R2 ",
                "  /tmp/private  ",
                " https://acct.r2.cloudflarestorage.com ",
                " callos-prod ",
                " ",
                " ak_123 ",
                " secret-with-spaces ",
                null);

        assertThat(normalized.provider()).isEqualTo("r2");
        assertThat(normalized.localDir()).isEqualTo("/tmp/private");
        assertThat(normalized.endpoint()).isEqualTo("https://acct.r2.cloudflarestorage.com");
        assertThat(normalized.bucket()).isEqualTo("callos-prod");
        assertThat(normalized.region()).isEqualTo("auto");
        assertThat(normalized.accessKey()).isEqualTo("ak_123");
        assertThat(normalized.secretKey()).isEqualTo(" secret-with-spaces ");
        assertThat(normalized.usePathStyleAccess()).isTrue();
    }
}
