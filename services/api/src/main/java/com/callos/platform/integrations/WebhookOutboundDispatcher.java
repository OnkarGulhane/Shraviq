package com.callos.platform.integrations;

import com.callos.platform.integrations.WebhookHttpClientPort.HttpDeliveryResult;
import com.callos.platform.integrations.WebhookSignatureService.SignedPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Shared outbound webhook formatter, header signer, and HTTP dispatch helper used by both
 * test probes and durable queue deliveries (INT-006, INT-007, TBD-016).
 */
@Component
public class WebhookOutboundDispatcher {

    private final IntegrationCatalogService catalogService;
    private final WebhookSecretCrypto secretCrypto;
    private final WebhookSignatureService signatureService;
    private final WebhookHttpClientPort httpClientPort;
    private final ObjectMapper objectMapper;

    public WebhookOutboundDispatcher(
            IntegrationCatalogService catalogService,
            WebhookSecretCrypto secretCrypto,
            WebhookSignatureService signatureService,
            WebhookHttpClientPort httpClientPort,
            ObjectMapper objectMapper) {
        this.catalogService = catalogService;
        this.secretCrypto = secretCrypto;
        this.signatureService = signatureService;
        this.httpClientPort = httpClientPort;
        this.objectMapper = objectMapper;
    }

    public HttpDeliveryResult dispatch(
            IntegrationEntity integration,
            UUID eventId,
            String eventType,
            String schemaVersion,
            UUID deliveryId,
            Map<String, Object> canonicalEnvelope) {
        Map<String, Object> formattedEnvelope =
                catalogService.enrichEnvelopeForConnector(integration, canonicalEnvelope);
        String bodyJson;
        try {
            bodyJson = objectMapper.writeValueAsString(formattedEnvelope);
        } catch (Exception ex) {
            return new HttpDeliveryResult(
                    false, null, 0, "SERIALIZATION_ERROR", false, "Failed to serialize event payload");
        }

        String secret = secretCrypto.decrypt(integration.getSecretCiphertext());
        SignedPayload signed = signatureService.sign(secret, Instant.now(), bodyJson);

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-CallOS-Event-Id", eventId.toString());
        headers.put("X-CallOS-Event-Type", eventType);
        headers.put("X-CallOS-Schema-Version", schemaVersion);
        headers.put("X-CallOS-Timestamp", String.valueOf(signed.timestampEpochSeconds()));
        headers.put("X-CallOS-Signature", signed.headerValue());
        headers.put("X-CallOS-Delivery-Id", deliveryId != null ? deliveryId.toString() : "probe");
        headers.put("X-CallOS-Connector", integration.getConnectorType().name());

        if (integration.getAuthHeaderName() != null
                && !integration.getAuthHeaderName().isBlank()
                && integration.getAuthTokenCiphertext() != null
                && !integration.getAuthHeaderName().toLowerCase(Locale.ROOT).startsWith("x-callos-")) {
            headers.put(
                    integration.getAuthHeaderName().trim(),
                    secretCrypto.decrypt(integration.getAuthTokenCiphertext()));
        }

        return httpClientPort.postJson(integration.getEndpointUrl(), headers, bodyJson);
    }
}
