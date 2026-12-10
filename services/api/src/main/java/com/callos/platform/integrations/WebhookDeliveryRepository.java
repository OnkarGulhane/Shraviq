package com.callos.platform.integrations;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WebhookDeliveryRepository
        extends JpaRepository<WebhookDeliveryEntity, UUID>, JpaSpecificationExecutor<WebhookDeliveryEntity> {

    Optional<WebhookDeliveryEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    long countByOrganizationIdAndStatusIn(UUID organizationId, Collection<WebhookDeliveryStatus> statuses);

    long countByOrganizationIdAndStatusAndCreatedAtAfter(
            UUID organizationId, WebhookDeliveryStatus status, Instant since);

    long countByOrganizationIdAndStatusInAndCreatedAtAfter(
            UUID organizationId, Collection<WebhookDeliveryStatus> statuses, Instant since);

    long countByStatusIn(Collection<WebhookDeliveryStatus> statuses);

    long countByStatus(WebhookDeliveryStatus status);

    @Query("""
            SELECT d.id FROM WebhookDeliveryEntity d
            WHERE d.organizationId = :orgId
              AND d.status IN :terminalStatuses
              AND d.updatedAt < :cutoff
            """)
    List<UUID> findTerminalDeliveryIdsBefore(
            @Param("orgId") UUID organizationId,
            @Param("terminalStatuses") Collection<WebhookDeliveryStatus> terminalStatuses,
            @Param("cutoff") Instant cutoff);

    @Modifying
    @Query("""
            UPDATE WebhookDeliveryEntity d
            SET d.replayedFromDeliveryId = null
            WHERE d.organizationId = :orgId
              AND d.replayedFromDeliveryId IN :deliveryIds
            """)
    void clearReplayReferences(
            @Param("orgId") UUID organizationId, @Param("deliveryIds") Collection<UUID> deliveryIds);

    @Modifying
    @Query("DELETE FROM WebhookDeliveryEntity d WHERE d.organizationId = :orgId AND d.id IN :deliveryIds")
    int deleteByOrganizationIdAndIdIn(
            @Param("orgId") UUID organizationId, @Param("deliveryIds") Collection<UUID> deliveryIds);

    @Query(
            value = "SELECT * FROM webhook_deliveries "
                    + "WHERE status IN ('QUEUED', 'RETRY_SCHEDULED') AND next_attempt_at <= :now "
                    + "ORDER BY next_attempt_at ASC, created_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<WebhookDeliveryEntity> lockDueDeliveries(
            @Param("now") Instant now, @Param("batchSize") int batchSize);
}
