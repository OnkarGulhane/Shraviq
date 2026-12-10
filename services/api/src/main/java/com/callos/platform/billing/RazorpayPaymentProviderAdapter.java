package com.callos.platform.billing;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.config.BillingProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Razorpay Orders & X-Razorpay-Signature webhook adapter ({@code app.billing.provider=razorpay}, TBD-014).
 */
@Component
@ConditionalOnProperty(name = "app.billing.provider", havingValue = "razorpay")
public class RazorpayPaymentProviderAdapter implements PaymentProviderPort {

    private static final Logger log = LoggerFactory.getLogger(RazorpayPaymentProviderAdapter.class);

    private final BillingProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public RazorpayPaymentProviderAdapter(BillingProperties properties, ObjectMapper objectMapper) {
        this(
                properties,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    RazorpayPaymentProviderAdapter(
            BillingProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        if (properties.razorpayKeyId().isBlank() || properties.razorpayKeySecret().isBlank()) {
            throw new IllegalStateException(
                    "app.billing.razorpay-key-id and razorpay-key-secret are required when app.billing.provider=razorpay");
        }
    }

    @Override
    public String providerName() {
        return "razorpay";
    }

    @Override
    public CreateOrderResult createOrder(CreateOrderRequest request) {
        String baseUrl = properties.razorpayBaseUrl().replaceAll("/+$", "");
        String basicAuth = Base64.getEncoder().encodeToString(
                (properties.razorpayKeyId() + ":" + properties.razorpayKeySecret())
                        .getBytes(StandardCharsets.UTF_8));
        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "amount", request.amountPaise(),
                    "currency", request.currency(),
                    "receipt", request.receipt(),
                    "notes", request.notes() == null ? Map.of() : request.notes()));
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/orders"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Basic " + basicAuth)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response =
                    httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Razorpay order creation failed status={}", response.statusCode());
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        "PAYMENT_PROVIDER_ERROR",
                        "Unable to initialize payment checkout session");
            }
            JsonNode root = objectMapper.readTree(response.body());
            String orderId = root.path("id").asText("");
            if (orderId.isBlank()) {
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        "PAYMENT_PROVIDER_ERROR",
                        "Payment gateway did not return an order identifier");
            }
            return new CreateOrderResult(orderId, properties.razorpayKeyId(), "RAZORPAY_CHECKOUT");
        } catch (ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "PAYMENT_PROVIDER_INTERRUPTED",
                    "Payment gateway request interrupted");
        } catch (IOException ex) {
            log.warn("Razorpay network failure", ex);
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "PAYMENT_PROVIDER_UNREACHABLE",
                    "Unable to reach payment provider");
        }
    }

    @Override
    public boolean verifyWebhookSignature(String rawPayload, String signatureHeader) {
        return MockPaymentProviderAdapter.verifyHmacHex(
                properties.razorpayWebhookSecret(), rawPayload, signatureHeader);
    }
}
