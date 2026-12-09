package com.callos.platform.identity;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Resend HTTP API adapter behind {@link EmailPort} (TBD-013 / ADR-006).
 */
@Component
@ConditionalOnProperty(name = "app.email.provider", havingValue = "resend")
public class ResendEmailAdapter implements EmailPort {

    private static final Logger log = LoggerFactory.getLogger(ResendEmailAdapter.class);

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public ResendEmailAdapter(AppProperties properties, ObjectMapper objectMapper) {
        this(
                properties,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    }

    ResendEmailAdapter(AppProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        if (properties.email().resendApiKey().isBlank()) {
            throw new IllegalStateException("app.email.resend-api-key is required when provider=resend");
        }
    }

    @Override
    public void sendInvitationEmail(InvitationEmail email) {
        String subject = "Invitation to join " + email.organizationName() + " on CallOS";
        String html = "<p>You have been invited to join <strong>"
                + escapeHtml(email.organizationName())
                + "</strong> as <strong>"
                + escapeHtml(email.roleName())
                + "</strong>.</p><p><a href=\""
                + escapeHtml(email.acceptUrl())
                + "\">Accept invitation</a></p>";
        send(email.toEmail(), subject, html, "INVITATION");
    }

    @Override
    public void sendPasswordResetEmail(PasswordResetEmail email) {
        String subject = "Reset your CallOS password";
        String html = "<p>Hello "
                + escapeHtml(email.fullName())
                + ",</p><p>Use the link below to reset your password. This link expires shortly and can be used once.</p>"
                + "<p><a href=\""
                + escapeHtml(email.resetUrl())
                + "\">Reset password</a></p>";
        send(email.toEmail(), subject, html, "PASSWORD_RESET");
    }

    private void send(String to, String subject, String html, String emailType) {
        String baseUrl = properties.email().resendBaseUrl().replaceAll("/+$", "");
        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "from", properties.email().fromAddress(),
                    "to", List.of(to),
                    "subject", subject,
                    "html", html));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/emails"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + properties.email().resendApiKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error(
                        "Resend email delivery failed type={} status={}",
                        emailType,
                        response.statusCode());
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        "EMAIL_DELIVERY_FAILED",
                        "Unable to send transactional email at this time");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "EMAIL_DELIVERY_FAILED",
                    "Unable to send transactional email at this time");
        } catch (IOException ex) {
            log.error("Resend email delivery IO failure type={}", emailType);
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "EMAIL_DELIVERY_FAILED",
                    "Unable to send transactional email at this time");
        }
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
