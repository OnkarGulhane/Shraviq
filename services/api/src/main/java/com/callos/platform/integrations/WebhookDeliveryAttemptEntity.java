package com.callos.platform.integrations;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "webhook_delivery_attempts")
public class WebhookDeliveryAttemptEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "delivery_id", nullable = false)
    private UUID deliveryId;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(name = "is_replay", nullable = false)
    private boolean replay;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "response_category", nullable = false, length = 64)
    private String responseCategory;

    @Column(name = "safe_diagnostic", length = 255)
    private String safeDiagnostic;

    @Column(name = "attempted_at", nullable = false)
    private Instant attemptedAt;

    protected WebhookDeliveryAttemptEntity() {}

    public WebhookDeliveryAttemptEntity(
            UUID id,
            UUID organizationId,
            UUID deliveryId,
            int attemptNumber,
            boolean replay,
            Integer httpStatus,
            Integer latencyMs,
            String responseCategory,
            String safeDiagnostic,
            Instant attemptedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.deliveryId = deliveryId;
        this.attemptNumber = attemptNumber;
        this.replay = replay;
        this.httpStatus = httpStatus;
        this.latencyMs = latencyMs;
        this.responseCategory = responseCategory;
        this.safeDiagnostic = safeDiagnostic;
        this.attemptedAt = attemptedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getDeliveryId() {
        return deliveryId;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public boolean isReplay() {
        return replay;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public String getResponseCategory() {
        return responseCategory;
    }

    public String getSafeDiagnostic() {
        return safeDiagnostic;
    }

    public Instant getAttemptedAt() {
        return attemptedAt;
    }
}
