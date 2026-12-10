package com.callos.platform.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_transactions")
public class PaymentTransactionEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "checkout_session_id")
    private UUID checkoutSessionId;

    @Column(nullable = false, length = 32)
    private String provider;

    @Column(name = "provider_payment_id", nullable = false, unique = true, length = 120)
    private String providerPaymentId;

    @Column(name = "provider_order_id", length = 120)
    private String providerOrderId;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "refunded_paise", nullable = false)
    private long refundedPaise;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "payment_method", length = 48)
    private String paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PaymentStatus status;

    @Column(name = "failure_code", length = 64)
    private String failureCode;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaymentTransactionEntity() {}

    public PaymentTransactionEntity(
            UUID id,
            UUID organizationId,
            UUID checkoutSessionId,
            String provider,
            String providerPaymentId,
            String providerOrderId,
            long amountPaise,
            String currency,
            String paymentMethod,
            PaymentStatus status,
            Instant paidAt,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.checkoutSessionId = checkoutSessionId;
        this.provider = provider;
        this.providerPaymentId = providerPaymentId;
        this.providerOrderId = providerOrderId;
        this.amountPaise = amountPaise;
        this.refundedPaise = 0;
        this.currency = currency;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.paidAt = paidAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getCheckoutSessionId() {
        return checkoutSessionId;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderPaymentId() {
        return providerPaymentId;
    }

    public String getProviderOrderId() {
        return providerOrderId;
    }

    public long getAmountPaise() {
        return amountPaise;
    }

    public long getRefundedPaise() {
        return refundedPaise;
    }

    public void setRefundedPaise(long refundedPaise) {
        this.refundedPaise = refundedPaise;
    }

    public String getCurrency() {
        return currency;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public void setStatus(PaymentStatus status) {
        this.status = status;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public void setFailureCode(String failureCode) {
        this.failureCode = failureCode;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(Instant paidAt) {
        this.paidAt = paidAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
