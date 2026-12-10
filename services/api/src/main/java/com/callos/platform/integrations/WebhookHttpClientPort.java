package com.callos.platform.integrations;

import java.util.Map;

/**
 * Outbound HTTPS transport abstraction for webhook deliveries and connection tests.
 */
public interface WebhookHttpClientPort {

    HttpDeliveryResult postJson(String endpointUrl, Map<String, String> headers, String jsonBody);

    record HttpDeliveryResult(
            boolean success,
            Integer httpStatus,
            int latencyMs,
            String responseCategory,
            boolean retryable,
            String safeDiagnostic) {}
}
