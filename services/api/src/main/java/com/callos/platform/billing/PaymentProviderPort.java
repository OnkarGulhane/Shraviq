package com.callos.platform.billing;

import java.util.Map;
import java.util.UUID;

/**
 * Vendor-neutral payment gateway port supporting checkout order creation and constant-time
 * HMAC webhook signature verification (BILL-006, BILL-007, TBD-014).
 */
public interface PaymentProviderPort {

    String providerName();

    CreateOrderResult createOrder(CreateOrderRequest request);

    boolean verifyWebhookSignature(String rawPayload, String signatureHeader);

    record CreateOrderRequest(
            UUID organizationId,
            UUID checkoutSessionId,
            long amountPaise,
            String currency,
            String receipt,
            Map<String, String> notes) {}

    record CreateOrderResult(
            String providerOrderId,
            String keyId,
            String checkoutMode) {}
}
