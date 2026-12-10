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
@Table(name = "payment_checkout_sessions")
public class PaymentCheckoutSessionEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "initiated_by_user_id", nullable = false)
    private UUID initiatedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "checkout_type", nullable = false, length = 32)
    private CheckoutType checkoutType;

    @Column(name = "target_plan_code", length = 40)
    private String targetPlanCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_billing_cycle", length = 16)
    private BillingCycle targetBillingCycle;

    @Column(name = "target_seat_count")
    private Integer targetSeatCount;

    @Column(name = "addon_code", length = 48)
    private String addonCode;

    @Column(name = "addon_quantity", nullable = false)
    private int addonQuantity;

    @Column(name = "subtotal_paise", nullable = false)
    private long subtotalPaise;

    @Column(name = "cgst_paise", nullable = false)
    private long cgstPaise;

    @Column(name = "sgst_paise", nullable = false)
    private long sgstPaise;

    @Column(name = "igst_paise", nullable = false)
    private long igstPaise;

    @Column(name = "tax_total_paise", nullable = false)
    private long taxTotalPaise;

    @Column(name = "total_paise", nullable = false)
    private long totalPaise;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 32)
    private String provider;

    @Column(name = "provider_order_id", nullable = false, unique = true, length = 120)
    private String providerOrderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private CheckoutSessionStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaymentCheckoutSessionEntity() {}

    public PaymentCheckoutSessionEntity(
            UUID id,
            UUID organizationId,
            UUID initiatedByUserId,
            CheckoutType checkoutType,
            String targetPlanCode,
            BillingCycle targetBillingCycle,
            Integer targetSeatCount,
            String addonCode,
            int addonQuantity,
            long subtotalPaise,
            long cgstPaise,
            long sgstPaise,
            long igstPaise,
            long taxTotalPaise,
            long totalPaise,
            String currency,
            String provider,
            String providerOrderId,
            CheckoutSessionStatus status,
            Instant expiresAt,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.initiatedByUserId = initiatedByUserId;
        this.checkoutType = checkoutType;
        this.targetPlanCode = targetPlanCode;
        this.targetBillingCycle = targetBillingCycle;
        this.targetSeatCount = targetSeatCount;
        this.addonCode = addonCode;
        this.addonQuantity = addonQuantity;
        this.subtotalPaise = subtotalPaise;
        this.cgstPaise = cgstPaise;
        this.sgstPaise = sgstPaise;
        this.igstPaise = igstPaise;
        this.taxTotalPaise = taxTotalPaise;
        this.totalPaise = totalPaise;
        this.currency = currency;
        this.provider = provider;
        this.providerOrderId = providerOrderId;
        this.status = status;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getInitiatedByUserId() {
        return initiatedByUserId;
    }

    public CheckoutType getCheckoutType() {
        return checkoutType;
    }

    public String getTargetPlanCode() {
        return targetPlanCode;
    }

    public BillingCycle getTargetBillingCycle() {
        return targetBillingCycle;
    }

    public Integer getTargetSeatCount() {
        return targetSeatCount;
    }

    public String getAddonCode() {
        return addonCode;
    }

    public int getAddonQuantity() {
        return addonQuantity;
    }

    public long getSubtotalPaise() {
        return subtotalPaise;
    }

    public long getCgstPaise() {
        return cgstPaise;
    }

    public long getSgstPaise() {
        return sgstPaise;
    }

    public long getIgstPaise() {
        return igstPaise;
    }

    public long getTaxTotalPaise() {
        return taxTotalPaise;
    }

    public long getTotalPaise() {
        return totalPaise;
    }

    public String getCurrency() {
        return currency;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderOrderId() {
        return providerOrderId;
    }

    public CheckoutSessionStatus getStatus() {
        return status;
    }

    public void setStatus(CheckoutSessionStatus status) {
        this.status = status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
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
