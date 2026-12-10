package com.callos.platform.integrations;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WebhookEventRepository extends JpaRepository<WebhookEventEntity, UUID> {

    Optional<WebhookEventEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<WebhookEventEntity> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    @Modifying
    @Query(
            value = "DELETE FROM webhook_events "
                    + "WHERE organization_id = :orgId AND created_at < :cutoff "
                    + "AND NOT EXISTS (SELECT 1 FROM webhook_deliveries d WHERE d.webhook_event_id = webhook_events.id)",
            nativeQuery = true)
    int deleteOrphanedBefore(@Param("orgId") UUID organizationId, @Param("cutoff") Instant cutoff);
}
