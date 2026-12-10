package com.callos.platform.billing;

/**
 * PRD §5.9 payment lifecycle states.
 */
public enum PaymentStatus {
    CREATED,
    PENDING,
    PAID,
    FAILED,
    REFUNDED,
    PARTIALLY_REFUNDED
}
