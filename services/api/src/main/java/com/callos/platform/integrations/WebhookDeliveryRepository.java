package com.callos.platform.integrations;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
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

    @Query(
            value = "SELECT * FROM webhook_deliveries "
                    + "WHERE status IN ('QUEUED', 'RETRY_SCHEDULED') AND next_attempt_at <= :now "
                    + "ORDER BY next_attempt_at ASC, created_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<WebhookDeliveryEntity> lockDueDeliveries(
            @Param("now") Instant now, @Param("batchSize") int batchSize);
}
