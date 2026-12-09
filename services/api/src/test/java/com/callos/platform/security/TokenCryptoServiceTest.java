package com.callos.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.callos.platform.config.AppProperties;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TokenCryptoServiceTest {

    private AppProperties testProperties(String secret, long accessTtlSeconds) {
        return new AppProperties(
                "callos",
                "test",
                "api",
                "0.1.0",
                "v1",
                "http://localhost:3000",
                new AppProperties.CorsProperties(List.of("http://localhost:3000")),
                new AppProperties.AuthProperties(
                        secret, accessTtlSeconds, 604800L, "callos_refresh", false, 1800L, 604800L),
                AppProperties.EmailProperties.defaults());
    }

    @Test
    void rejectsShortJwtSecretAtStartup() {
        AppProperties weakProps = testProperties("too-short-secret", 900L);
        assertThatThrownBy(() -> new TokenCryptoService(weakProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    @Test
    void hashesAndVerifiesPasswordsAndEnforcesPasswordPolicy() {
        TokenCryptoService service =
                new TokenCryptoService(testProperties("01234567890123456789012345678901", 900L));

        String hash = service.hashPassword("SecretPass1");
        assertThat(hash).isNotEqualTo("SecretPass1").startsWith("$2");
        assertThat(service.matchesPassword("SecretPass1", hash)).isTrue();
        assertThat(service.matchesPassword("WrongPass1", hash)).isFalse();

        assertThat(service.meetsPasswordPolicy("ValidPass1")).isTrue();
        assertThat(service.meetsPasswordPolicy("short1A")).isFalse();
        assertThat(service.meetsPasswordPolicy("alllowercase1")).isFalse();
        assertThat(service.meetsPasswordPolicy("ALLUPPERCASE1")).isFalse();
        assertThat(service.meetsPasswordPolicy("NoDigitsHere")).isFalse();
    }

    @Test
    void createsAndParsesJwtAndRejectsTamperedTokens() {
        TokenCryptoService service =
                new TokenCryptoService(testProperties("01234567890123456789012345678901", 900L));
        UUID userId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();

        String jwt = service.createAccessToken(userId, "owner@example.com", 3L, orgId, familyId);
        Optional<TokenCryptoService.AccessTokenClaims> parsed = service.parseAccessToken(jwt);

        assertThat(parsed).isPresent();
        assertThat(parsed.get().userId()).isEqualTo(userId);
        assertThat(parsed.get().email()).isEqualTo("owner@example.com");
        assertThat(parsed.get().tokenVersion()).isEqualTo(3L);
        assertThat(parsed.get().organizationId()).isEqualTo(orgId);
        assertThat(parsed.get().sessionFamilyId()).isEqualTo(familyId);

        assertThat(service.parseAccessToken(jwt + "tampered")).isEmpty();
        assertThat(service.parseAccessToken("not-a-jwt")).isEmpty();
    }

    @Test
    void generatesUniqueOpaqueTokensAndDeterministicSha256Hex() {
        TokenCryptoService service =
                new TokenCryptoService(testProperties("01234567890123456789012345678901", 900L));

        String t1 = service.generateOpaqueToken();
        String t2 = service.generateOpaqueToken();

        assertThat(t1).isNotBlank().isNotEqualTo(t2);
        assertThat(service.sha256Hex(t1)).hasSize(64).isEqualTo(service.sha256Hex(t1));
        assertThat(service.sha256Hex(t1)).isNotEqualTo(service.sha256Hex(t2));
    }
}
