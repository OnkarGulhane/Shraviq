package com.callos.platform.integrations;

import com.callos.platform.config.IntegrationProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Encrypts webhook signing secrets and connector credentials at rest using AES-256-GCM (INT-004).
 */
@Component
public class WebhookSecretCrypto {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey secretKey;

    public WebhookSecretCrypto(IntegrationProperties properties) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha256.digest(
                    properties.secretEncryptionKey().getBytes(StandardCharsets.UTF_8));
            this.secretKey = new SecretKeySpec(keyBytes, "AES");
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to initialize webhook encryption key", ex);
        }
    }

    public String generateSigningSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "whsec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            throw new IllegalArgumentException("Plaintext secret cannot be blank");
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            ByteBuffer combined = ByteBuffer.allocate(iv.length + ciphertext.length);
            combined.put(iv);
            combined.put(ciphertext);
            return "v1:" + Base64.getEncoder().encodeToString(combined.array());
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt integration secret", ex);
        }
    }

    public String decrypt(String encoded) {
        if (encoded == null || !encoded.startsWith("v1:")) {
            throw new IllegalArgumentException("Unsupported secret ciphertext format");
        }
        try {
            byte[] combined = Base64.getDecoder().decode(encoded.substring(3));
            if (combined.length <= IV_BYTES) {
                throw new IllegalArgumentException("Invalid encrypted secret payload");
            }
            byte[] iv = new byte[IV_BYTES];
            byte[] ciphertext = new byte[combined.length - IV_BYTES];
            System.arraycopy(combined, 0, iv, 0, IV_BYTES);
            System.arraycopy(combined, IV_BYTES, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to decrypt integration secret", ex);
        }
    }

    public static String extractLast4(String secret) {
        if (secret == null || secret.isEmpty()) {
            return "";
        }
        return secret.length() <= 4 ? secret : secret.substring(secret.length() - 4);
    }

    public static String maskLast4(String last4) {
        if (last4 == null || last4.isBlank()) {
            return null;
        }
        return "••••" + last4.trim();
    }
}
