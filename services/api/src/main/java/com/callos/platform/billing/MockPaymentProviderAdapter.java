package com.callos.platform.billing;

import com.callos.platform.config.BillingProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Deterministic local/CI payment provider adapter supporting real HMAC-SHA256 webhook verification
 * without calling external gateways ({@code app.billing.provider=mock}).
 */
@Component
@ConditionalOnProperty(name = "app.billing.provider", havingValue = "mock", matchIfMissing = true)
public class MockPaymentProviderAdapter implements PaymentProviderPort {

    private static final HexFormat HEX = HexFormat.of();

    private final BillingProperties properties;

    public MockPaymentProviderAdapter(BillingProperties properties) {
        this.properties = properties;
    }

    @Override
    public String providerName() {
        return "mock";
    }

    @Override
    public CreateOrderResult createOrder(CreateOrderRequest request) {
        String orderId = "order_mock_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        return new CreateOrderResult(orderId, "rzp_test_mock_key", "MOCK_SANDBOX");
    }

    @Override
    public boolean verifyWebhookSignature(String rawPayload, String signatureHeader) {
        return verifyHmacHex(properties.razorpayWebhookSecret(), rawPayload, signatureHeader);
    }

    public static String signPayloadHex(String secret, String rawPayload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HEX.formatHex(mac.doFinal(rawPayload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to compute payment webhook signature", ex);
        }
    }

    static boolean verifyHmacHex(String secret, String rawPayload, String signatureHeader) {
        if (secret == null || secret.isBlank() || rawPayload == null || signatureHeader == null) {
            return false;
        }
        String expected = signPayloadHex(secret, rawPayload);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }
}
