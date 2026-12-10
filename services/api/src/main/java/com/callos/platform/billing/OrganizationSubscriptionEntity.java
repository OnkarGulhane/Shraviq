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
@Table(name = "organization_subscriptions")
public class OrganizationSubscriptionEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false, unique = true)
    private UUID organizationId;

    @Column(name = "plan_code", nullable = false, length = 40)
    private String planCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", nullable = false, length = 16)
    private BillingCycle billingCycle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private SubscriptionStatus status;

    @Column(name = "seat_limit", nullable = false)
    private int seatLimit;

    @Column(name = "base_storage_bytes", nullable = false)
    private long baseStorageBytes;

    @Column(name = "addon_storage_bytes", nullable = false)
    private long addonStorageBytes;

    @Column(name = "base_transcription_minutes", nullable = false)
    private int baseTranscriptionMinutes;

    @Column(name = "addon_transcription_minutes", nullable = false)
    private int addonTranscriptionMinutes;

    @Column(name = "current_period_start", nullable = false)
    private Instant currentPeriodStart;

    @Column(name = "current_period_end", nullable = false)
    private Instant currentPeriodEnd;

    @Column(name = "grace_until")
    private Instant graceUntil;

    @Column(name = "cancel_at_period_end", nullable = false)
    private boolean cancelAtPeriodEnd;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "provider_customer_ref", length = 120)
    private String providerCustomerRef;

    @Column(name = "provider_subscription_ref", length = 120)
    private String providerSubscriptionRef;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OrganizationSubscriptionEntity() {}

    public OrganizationSubscriptionEntity(
            UUID id,
            UUID organizationId,
            String planCode,
            BillingCycle billingCycle,
            SubscriptionStatus status,
            int seatLimit,
            long baseStorageBytes,
            long addonStorageBytes,
            int baseTranscriptionMinutes,
            int addonTranscriptionMinutes,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.planCode = planCode;
        this.billingCycle = billingCycle;
        this.status = status;
        this.seatLimit = seatLimit;
        this.baseStorageBytes = baseStorageBytes;
        this.addonStorageBytes = addonStorageBytes;
        this.baseTranscriptionMinutes = baseTranscriptionMinutes;
        this.addonTranscriptionMinutes = addonTranscriptionMinutes;
        this.currentPeriodStart = currentPeriodStart;
        this.currentPeriodEnd = currentPeriodEnd;
        this.cancelAtPeriodEnd = false;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public long totalStorageBytes() {
        return baseStorageBytes + addonStorageBytes;
    }

    public int totalTranscriptionMinutes() {
        return baseTranscriptionMinutes + addonTranscriptionMinutes;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getPlanCode() {
        return planCode;
    }

    public void setPlanCode(String planCode) {
        this.planCode = planCode;
    }

    public BillingCycle getBillingCycle() {
        return billingCycle;
    }

    public void setBillingCycle(BillingCycle billingCycle) {
        this.billingCycle = billingCycle;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public void setStatus(SubscriptionStatus status) {
        this.status = status;
    }

    public int getSeatLimit() {
        return seatLimit;
    }

    public void setSeatLimit(int seatLimit) {
        this.seatLimit = seatLimit;
    }

    public long getBaseStorageBytes() {
        return baseStorageBytes;
    }

    public void setBaseStorageBytes(long baseStorageBytes) {
        this.baseStorageBytes = baseStorageBytes;
    }

    public long getAddonStorageBytes() {
        return addonStorageBytes;
    }

    public void setAddonStorageBytes(long addonStorageBytes) {
        this.addonStorageBytes = addonStorageBytes;
    }

    public int getBaseTranscriptionMinutes() {
        return baseTranscriptionMinutes;
    }

    public void setBaseTranscriptionMinutes(int baseTranscriptionMinutes) {
        this.baseTranscriptionMinutes = baseTranscriptionMinutes;
    }

    public int getAddonTranscriptionMinutes() {
        return addonTranscriptionMinutes;
    }

    public void setAddonTranscriptionMinutes(int addonTranscriptionMinutes) {
        this.addonTranscriptionMinutes = addonTranscriptionMinutes;
    }

    public Instant getCurrentPeriodStart() {
        return currentPeriodStart;
    }

    public void setCurrentPeriodStart(Instant currentPeriodStart) {
        this.currentPeriodStart = currentPeriodStart;
    }

    public Instant getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }

    public void setCurrentPeriodEnd(Instant currentPeriodEnd) {
        this.currentPeriodEnd = currentPeriodEnd;
    }

    public Instant getGraceUntil() {
        return graceUntil;
    }

    public void setGraceUntil(Instant graceUntil) {
        this.graceUntil = graceUntil;
    }

    public boolean isCancelAtPeriodEnd() {
        return cancelAtPeriodEnd;
    }

    public void setCancelAtPeriodEnd(boolean cancelAtPeriodEnd) {
        this.cancelAtPeriodEnd = cancelAtPeriodEnd;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    public String getProviderCustomerRef() {
        return providerCustomerRef;
    }

    public void setProviderCustomerRef(String providerCustomerRef) {
        this.providerCustomerRef = providerCustomerRef;
    }

    public String getProviderSubscriptionRef() {
        return providerSubscriptionRef;
    }

    public void setProviderSubscriptionRef(String providerSubscriptionRef) {
        this.providerSubscriptionRef = providerSubscriptionRef;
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
