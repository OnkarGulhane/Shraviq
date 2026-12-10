package com.callos.platform.integrations;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEventRepository extends JpaRepository<WebhookEventEntity, UUID> {

    Optional<WebhookEventEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<WebhookEventEntity> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);
}
