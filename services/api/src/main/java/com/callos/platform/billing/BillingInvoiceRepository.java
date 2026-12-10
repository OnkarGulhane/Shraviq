package com.callos.platform.billing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillingInvoiceRepository extends JpaRepository<BillingInvoiceEntity, UUID> {

    List<BillingInvoiceEntity> findByOrganizationIdOrderByIssuedAtDesc(UUID organizationId);

    Optional<BillingInvoiceEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<BillingInvoiceEntity> findByPaymentTransactionId(UUID paymentTransactionId);

    @Query(
            value = "SELECT COALESCE(MAX(sequence_num), 0) FROM billing_invoices WHERE invoice_month_key = :monthKey",
            nativeQuery = true)
    int findMaxSequenceForMonth(@Param("monthKey") String monthKey);
}
