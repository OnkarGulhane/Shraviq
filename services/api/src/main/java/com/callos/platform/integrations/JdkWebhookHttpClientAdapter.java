package com.callos.platform.integrations;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.config.IntegrationProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Default JDK {@link HttpClient} webhook delivery adapter enforcing fresh SSRF / DNS-rebinding
 * validation immediately prior to dispatch (INT-013).
 */
@Component
public class JdkWebhookHttpClientAdapter implements WebhookHttpClientPort {

    private static final Logger log = LoggerFactory.getLogger(JdkWebhookHttpClientAdapter.class);

    private final WebhookDestinationValidator destinationValidator;
    private final IntegrationProperties properties;
    private final HttpClient httpClient;

    @Autowired
    public JdkWebhookHttpClientAdapter(
            WebhookDestinationValidator destinationValidator,
            IntegrationProperties properties) {
        this(
                destinationValidator,
                properties,
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofMillis(properties.connectTimeoutMillis()))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build());
    }

    JdkWebhookHttpClientAdapter(
            WebhookDestinationValidator destinationValidator,
            IntegrationProperties properties,
            HttpClient httpClient) {
        this.destinationValidator = destinationValidator;
        this.properties = properties;
        this.httpClient = httpClient;
    }

    @Override
    public HttpDeliveryResult postJson(
            String endpointUrl, Map<String, String> headers, String jsonBody) {
        long startNanos = System.nanoTime();
        URI safeUri;
        try {
            safeUri = destinationValidator.validateForDispatch(endpointUrl);
        } catch (ApiException ex) {
            return new HttpDeliveryResult(
                    false,
                    null,
                    elapsedMs(startNanos),
                    "SSRF_BLOCKED",
                    false,
                    ex.getMessage());
        }

        try {
            HttpRequest.Builder req = HttpRequest.newBuilder()
                    .uri(safeUri)
                    .timeout(Duration.ofMillis(properties.requestTimeoutMillis()))
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "CallOS-Webhook-Dispatcher/1.0");
            if (headers != null) {
                headers.forEach((k, v) -> {
                    if (k != null && !k.isBlank() && v != null) {
                        req.header(k, v);
                    }
                });
            }
            HttpResponse<String> response = httpClient.send(
                    req.POST(HttpRequest.BodyPublishers.ofString(jsonBody)).build(),
                    HttpResponse.BodyHandlers.ofString());

            int status = response.statusCode();
            int latencyMs = elapsedMs(startNanos);
            if (status >= 200 && status < 300) {
                return new HttpDeliveryResult(
                        true, status, latencyMs, "DELIVERED", false, "Delivered HTTP " + status);
            }
            if (status >= 300 && status < 400) {
                return new HttpDeliveryResult(
                        false,
                        status,
                        latencyMs,
                        "REDIRECT_BLOCKED",
                        false,
                        "Redirects are not followed for security (" + status + ")");
            }
            if (status == 408 || status == 429 || status >= 500) {
                return new HttpDeliveryResult(
                        false,
                        status,
                        latencyMs,
                        status >= 500 ? "HTTP_5XX" : "HTTP_" + status,
                        true,
                        "Receiver returned transient HTTP " + status);
            }
            return new HttpDeliveryResult(
                    false,
                    status,
                    latencyMs,
                    "HTTP_4XX",
                    false,
                    "Receiver rejected webhook payload (HTTP " + status + ")");
        } catch (HttpTimeoutException ex) {
            return new HttpDeliveryResult(
                    false, null, elapsedMs(startNanos), "TIMEOUT", true, "Webhook request timed out");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new HttpDeliveryResult(
                    false, null, elapsedMs(startNanos), "INTERRUPTED", true, "Webhook delivery interrupted");
        } catch (IOException ex) {
            log.warn("Webhook network failure host={}", safeUri.getHost(), ex);
            return new HttpDeliveryResult(
                    false, null, elapsedMs(startNanos), "NETWORK_ERROR", true, "Unable to reach webhook endpoint");
        }
    }

    private static int elapsedMs(long startNanos) {
        return (int) Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }
}
