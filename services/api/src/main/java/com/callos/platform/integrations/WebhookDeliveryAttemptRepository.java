package com.callos.platform.integrations;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookDeliveryAttemptRepository
        extends JpaRepository<WebhookDeliveryAttemptEntity, UUID> {

    List<WebhookDeliveryAttemptEntity> findByOrganizationIdAndDeliveryIdOrderByAttemptedAtDesc(
            UUID organizationId, UUID deliveryId);

    void deleteByOrganizationIdAndDeliveryIdIn(UUID organizationId, Collection<UUID> deliveryIds);
}
