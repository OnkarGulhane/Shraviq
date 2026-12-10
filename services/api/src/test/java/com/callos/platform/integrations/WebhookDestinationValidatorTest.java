package com.callos.platform.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.callos.platform.api.v1.error.ApiException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class WebhookDestinationValidatorTest {

    @Test
    void acceptsValidPublicHttpsEndpoints() {
        WebhookDestinationValidator validator = new WebhookDestinationValidator(
                host -> new InetAddress[] {InetAddress.getByAddress(new byte[] {93, (byte) 184, (byte) 216, 34})});

        assertThat(validator.validateForRegistration("https://hooks.zoho.com/flow/trigger?key=abc"))
                .isEqualTo("https://hooks.zoho.com/flow/trigger?key=abc");
        assertThat(validator.validateForDispatch("https://hooks.zapier.com/hooks/catch/1/xyz").getHost())
                .isEqualTo("hooks.zapier.com");
    }

    @Test
    void blocksNonHttpsLocalhostPrivateMetadataObfuscatedAndDnsRebindingTargets() {
        WebhookDestinationValidator validator = new WebhookDestinationValidator(
                host -> {
                    throw new UnknownHostException("offline");
                });

        List<String> unsafeUrls = List.of(
                "http://hooks.example.com/webhook",
                "https://user:pass@hooks.example.com/webhook",
                "https://localhost/webhook",
                "https://api.internal/webhook",
                "https://service.local/webhook",
                "https://127.0.0.1/webhook",
                "https://10.0.0.5/webhook",
                "https://172.16.10.2/webhook",
                "https://192.168.1.50/webhook",
                "https://169.254.169.254/latest/meta-data/",
                "https://100.64.0.10/webhook",
                "https://[::1]/webhook",
                "https://[fc00::1]/webhook",
                "https://[fe80::1]/webhook",
                "https://[::ffff:127.0.0.1]/webhook",
                "https://2130706433/webhook",
                "https://0x7f000001/webhook",
                "https://0177.0.0.1/webhook",
                "https://singlelabel/webhook");

        for (String url : unsafeUrls) {
            assertThatThrownBy(() -> validator.validateForRegistration(url))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }

        WebhookDestinationValidator rebindingValidator = new WebhookDestinationValidator(
                host -> new InetAddress[] {
                    InetAddress.getByAddress(new byte[] {(byte) 169, (byte) 254, (byte) 169, (byte) 254})
                });
        assertThatThrownBy(() -> rebindingValidator.validateForRegistration("https://evil-rebind.example.com/hook"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("SSRF_DESTINATION_BLOCKED"));
        assertThatThrownBy(() -> rebindingValidator.validateForDispatch("https://evil-rebind.example.com/hook"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("SSRF_DESTINATION_BLOCKED"));
    }
}
