package com.callos.platform.billing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentTransactionRepository
        extends JpaRepository<PaymentTransactionEntity, UUID> {

    List<PaymentTransactionEntity> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    Optional<PaymentTransactionEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<PaymentTransactionEntity> findByProviderPaymentId(String providerPaymentId);
}
