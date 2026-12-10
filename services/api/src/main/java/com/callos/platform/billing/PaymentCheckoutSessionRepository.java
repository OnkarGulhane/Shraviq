package com.callos.platform.billing;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentCheckoutSessionRepository
        extends JpaRepository<PaymentCheckoutSessionEntity, UUID> {

    Optional<PaymentCheckoutSessionEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<PaymentCheckoutSessionEntity> findByProviderOrderId(String providerOrderId);
}
