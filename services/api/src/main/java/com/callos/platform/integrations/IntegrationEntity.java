package com.callos.platform.integrations;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "integrations")
public class IntegrationEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "connector_type", nullable = false, length = 40)
    private IntegrationConnectorType connectorType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private IntegrationStatus status;

    @Column(name = "endpoint_url", nullable = false, length = 1024)
    private String endpointUrl;

    @Column(name = "subscribed_events_json", nullable = false, columnDefinition = "TEXT")
    private String subscribedEventsJson;

    @Column(name = "secret_ciphertext", nullable = false, columnDefinition = "TEXT")
    private String secretCiphertext;

    @Column(name = "secret_last4", nullable = false, length = 8)
    private String secretLast4;

    @Column(name = "auth_header_name", length = 64)
    private String authHeaderName;

    @Column(name = "auth_token_ciphertext", columnDefinition = "TEXT")
    private String authTokenCiphertext;

    @Column(name = "auth_token_last4", length = 8)
    private String authTokenLast4;

    @Column(name = "config_json", nullable = false, columnDefinition = "TEXT")
    private String configJson;

    @Column(name = "last_tested_at")
    private Instant lastTestedAt;

    @Column(name = "last_test_status", length = 32)
    private String lastTestStatus;

    @Column(name = "last_test_message", length = 255)
    private String lastTestMessage;

    @Column(name = "last_delivery_at")
    private Instant lastDeliveryAt;

    @Column(name = "last_delivery_status", length = 32)
    private String lastDeliveryStatus;

    @Column(name = "created_by_user_id", nullable = false)
    private UUID createdByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected IntegrationEntity() {}

    public IntegrationEntity(
            UUID id,
            UUID organizationId,
            String name,
            IntegrationConnectorType connectorType,
            IntegrationStatus status,
            String endpointUrl,
            String subscribedEventsJson,
            String secretCiphertext,
            String secretLast4,
            String authHeaderName,
            String authTokenCiphertext,
            String authTokenLast4,
            String configJson,
            UUID createdByUserId,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.name = name;
        this.connectorType = connectorType;
        this.status = status;
        this.endpointUrl = endpointUrl;
        this.subscribedEventsJson = subscribedEventsJson;
        this.secretCiphertext = secretCiphertext;
        this.secretLast4 = secretLast4;
        this.authHeaderName = authHeaderName;
        this.authTokenCiphertext = authTokenCiphertext;
        this.authTokenLast4 = authTokenLast4;
        this.configJson = configJson;
        this.createdByUserId = createdByUserId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public IntegrationConnectorType getConnectorType() {
        return connectorType;
    }

    public IntegrationStatus getStatus() {
        return status;
    }

    public void setStatus(IntegrationStatus status) {
        this.status = status;
    }

    public String getEndpointUrl() {
        return endpointUrl;
    }

    public void setEndpointUrl(String endpointUrl) {
        this.endpointUrl = endpointUrl;
    }

    public String getSubscribedEventsJson() {
        return subscribedEventsJson;
    }

    public void setSubscribedEventsJson(String subscribedEventsJson) {
        this.subscribedEventsJson = subscribedEventsJson;
    }

    public String getSecretCiphertext() {
        return secretCiphertext;
    }

    public void setSecretCiphertext(String secretCiphertext) {
        this.secretCiphertext = secretCiphertext;
    }

    public String getSecretLast4() {
        return secretLast4;
    }

    public void setSecretLast4(String secretLast4) {
        this.secretLast4 = secretLast4;
    }

    public String getAuthHeaderName() {
        return authHeaderName;
    }

    public void setAuthHeaderName(String authHeaderName) {
        this.authHeaderName = authHeaderName;
    }

    public String getAuthTokenCiphertext() {
        return authTokenCiphertext;
    }

    public void setAuthTokenCiphertext(String authTokenCiphertext) {
        this.authTokenCiphertext = authTokenCiphertext;
    }

    public String getAuthTokenLast4() {
        return authTokenLast4;
    }

    public void setAuthTokenLast4(String authTokenLast4) {
        this.authTokenLast4 = authTokenLast4;
    }

    public String getConfigJson() {
        return configJson;
    }

    public void setConfigJson(String configJson) {
        this.configJson = configJson;
    }

    public Instant getLastTestedAt() {
        return lastTestedAt;
    }

    public void setLastTestedAt(Instant lastTestedAt) {
        this.lastTestedAt = lastTestedAt;
    }

    public String getLastTestStatus() {
        return lastTestStatus;
    }

    public void setLastTestStatus(String lastTestStatus) {
        this.lastTestStatus = lastTestStatus;
    }

    public String getLastTestMessage() {
        return lastTestMessage;
    }

    public void setLastTestMessage(String lastTestMessage) {
        this.lastTestMessage = lastTestMessage;
    }

    public Instant getLastDeliveryAt() {
        return lastDeliveryAt;
    }

    public void setLastDeliveryAt(Instant lastDeliveryAt) {
        this.lastDeliveryAt = lastDeliveryAt;
    }

    public String getLastDeliveryStatus() {
        return lastDeliveryStatus;
    }

    public void setLastDeliveryStatus(String lastDeliveryStatus) {
        this.lastDeliveryStatus = lastDeliveryStatus;
    }

    public UUID getCreatedByUserId() {
        return createdByUserId;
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
