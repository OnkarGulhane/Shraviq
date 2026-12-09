package com.callos.platform.crm;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Decouples {@code crm} contact timeline/merge workflows from {@code deals} concrete entities.
 */
public interface ContactDealsPort {

    List<DealSummaryForContact> findDealsForContact(UUID organizationId, UUID contactId);

    void reassignDeals(UUID organizationId, UUID sourceContactId, UUID targetContactId);

    record DealSummaryForContact(
            UUID id,
            String title,
            String status,
            BigDecimal amount,
            String currency,
            Instant lastActivityAt,
            Instant actualCloseAt) {}
}
