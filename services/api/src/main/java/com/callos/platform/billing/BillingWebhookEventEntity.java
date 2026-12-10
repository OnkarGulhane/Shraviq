package com.callos.platform.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "billing_webhook_events")
public class BillingWebhookEventEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 32)
    private String provider;

    @Column(name = "provider_event_id", nullable = false, length = 120)
    private String providerEventId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "organization_id")
    private UUID organizationId;

    @Column(name = "signature_verified", nullable = false)
    private boolean signatureVerified;

    @Column(name = "processing_status", nullable = false, length = 32)
    private String processingStatus;

    @Column(name = "payload_hash_sha256", nullable = false, length = 64)
    private String payloadHashSha256;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected BillingWebhookEventEntity() {}

    public BillingWebhookEventEntity(
            UUID id,
            String provider,
            String providerEventId,
            String eventType,
            UUID organizationId,
            boolean signatureVerified,
            String processingStatus,
            String payloadHashSha256,
            Instant receivedAt) {
        this.id = id;
        this.provider = provider;
        this.providerEventId = providerEventId;
        this.eventType = eventType;
        this.organizationId = organizationId;
        this.signatureVerified = signatureVerified;
        this.processingStatus = processingStatus;
        this.payloadHashSha256 = payloadHashSha256;
        this.receivedAt = receivedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderEventId() {
        return providerEventId;
    }

    public String getEventType() {
        return eventType;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public boolean isSignatureVerified() {
        return signatureVerified;
    }

    public String getProcessingStatus() {
        return processingStatus;
    }

    public void setProcessingStatus(String processingStatus) {
        this.processingStatus = processingStatus;
    }

    public String getPayloadHashSha256() {
        return payloadHashSha256;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }
}
