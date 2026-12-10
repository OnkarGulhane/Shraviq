package com.callos.platform.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.callos.platform.config.IntegrationProperties;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class WebhookCryptoAndSignatureTest {

    @Test
    void encryptsSecretsWithUniqueRandomIvDetectsTamperingAndMasksPlaintext() {
        WebhookSecretCrypto crypto = new WebhookSecretCrypto(IntegrationProperties.defaults());
        String secret = crypto.generateSigningSecret();
        assertThat(secret).startsWith("whsec_");

        String cipher1 = crypto.encrypt(secret);
        String cipher2 = crypto.encrypt(secret);
        assertThat(cipher1).isNotEqualTo(cipher2);
        assertThat(crypto.decrypt(cipher1)).isEqualTo(secret);
        assertThat(crypto.decrypt(cipher2)).isEqualTo(secret);
        assertThat(WebhookSecretCrypto.maskLast4(WebhookSecretCrypto.extractLast4(secret)))
                .isEqualTo("••••" + secret.substring(secret.length() - 4));

        String tampered = cipher1.substring(0, cipher1.length() - 2) + "AA";
        assertThatThrownBy(() -> crypto.decrypt(tampered))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void signsPayloadsWithHmacSha256AndRejectsTamperedOrStaleReplayedRequests() {
        WebhookSignatureService signer = new WebhookSignatureService();
        String secret = "whsec_test_signing_secret_123";
        String body = "{\"eventType\":\"opportunity.status_changed\"}";
        Instant signedAt = Instant.parse("2026-12-10T10:00:00Z");

        WebhookSignatureService.SignedPayload signed = signer.sign(secret, signedAt, body);
        assertThat(signed.headerValue()).startsWith("t=1796896800,v1=");

        assertThat(signer.verify(secret, signed.headerValue(), body, signedAt.plusSeconds(45), 300))
                .isTrue();
        assertThat(signer.verify(secret, signed.headerValue(), body + " ", signedAt.plusSeconds(10), 300))
                .isFalse();
        assertThat(signer.verify("wrong_secret", signed.headerValue(), body, signedAt.plusSeconds(10), 300))
                .isFalse();
        // Outside 300s replay window must be rejected
        assertThat(signer.verify(secret, signed.headerValue(), body, signedAt.plusSeconds(305), 300))
                .isFalse();
    }
}
