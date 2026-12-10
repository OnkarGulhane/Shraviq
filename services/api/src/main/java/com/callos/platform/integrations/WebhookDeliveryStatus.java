package com.callos.platform.integrations;

/**
 * SRS §10.3 webhook delivery lifecycle state machine.
 */
public enum WebhookDeliveryStatus {
    QUEUED,
    SENDING,
    DELIVERED,
    RETRY_SCHEDULED,
    FAILED,
    DEAD_LETTER
}
