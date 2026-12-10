package com.callos.platform.billing;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillingWebhookEventRepository
        extends JpaRepository<BillingWebhookEventEntity, UUID> {

    Optional<BillingWebhookEventEntity> findByProviderAndProviderEventId(
            String provider, String providerEventId);
}
