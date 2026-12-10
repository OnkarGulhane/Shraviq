package com.callos.platform.integrations;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Produces and verifies timestamped HMAC-SHA256 webhook signatures to guarantee authenticity
 * and replay protection (INT-006, INT-007).
 *
 * <p>Signature header format: {@code X-CallOS-Signature: t=<epochSeconds>,v1=<hexHmacSha256>}
 * over {@code "<epochSeconds>.<rawRequestBody>"}.
 */
@Component
public class WebhookSignatureService {

    private static final HexFormat HEX = HexFormat.of();

    public SignedPayload sign(String secret, Instant timestamp, String rawBody) {
        long epochSeconds = timestamp.getEpochSecond();
        String signatureHex = computeHmacHex(secret, epochSeconds + "." + rawBody);
        String headerValue = "t=" + epochSeconds + ",v1=" + signatureHex;
        return new SignedPayload(epochSeconds, signatureHex, headerValue);
    }

    public boolean verify(
            String secret,
            String signatureHeader,
            String rawBody,
            Instant verificationTime,
            long maxSkewSeconds) {
        if (secret == null || secret.isBlank() || signatureHeader == null || rawBody == null) {
            return false;
        }
        String parsedTimestamp = null;
        String parsedV1 = null;
        for (String part : signatureHeader.split(",")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("t=")) {
                parsedTimestamp = trimmed.substring(2);
            } else if (trimmed.startsWith("v1=")) {
                parsedV1 = trimmed.substring(3);
            }
        }
        if (parsedTimestamp == null || parsedV1 == null) {
            return false;
        }
        long ts;
        try {
            ts = Long.parseLong(parsedTimestamp);
        } catch (NumberFormatException ex) {
            return false;
        }
        long skew = Math.abs(verificationTime.getEpochSecond() - ts);
        if (skew > maxSkewSeconds) {
            return false;
        }

        String expected = computeHmacHex(secret, parsedTimestamp + "." + rawBody);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                parsedV1.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }

    private static String computeHmacHex(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed computing HMAC-SHA256 signature", ex);
        }
    }

    public record SignedPayload(long timestampEpochSeconds, String v1Hex, String headerValue) {}
}
