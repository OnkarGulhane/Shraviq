package com.callos.platform.deals;

import com.callos.platform.crm.ContactDealsPort;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Exposes deal summaries and contact-reassignment operations to {@code crm} without
 * introducing a bidirectional compile dependency between packages.
 */
@Component
public class ContactDealsAdapter implements ContactDealsPort {

    private final OpportunityRepository opportunityRepository;

    public ContactDealsAdapter(OpportunityRepository opportunityRepository) {
        this.opportunityRepository = opportunityRepository;
    }

    @Override
    public List<DealSummaryForContact> findDealsForContact(UUID organizationId, UUID contactId) {
        return opportunityRepository
                .findByOrganizationIdAndContactIdOrderByLastActivityAtDesc(organizationId, contactId)
                .stream()
                .map(o -> new DealSummaryForContact(
                        o.getId(),
                        o.getTitle(),
                        o.getStatus().name(),
                        o.getAmount(),
                        o.getCurrency(),
                        o.getLastActivityAt(),
                        o.getActualCloseAt()))
                .toList();
    }

    @Override
    public void reassignDeals(UUID organizationId, UUID sourceContactId, UUID targetContactId) {
        List<OpportunityEntity> deals =
                opportunityRepository.findByOrganizationIdAndContactIdOrderByLastActivityAtDesc(
                        organizationId, sourceContactId);
        for (OpportunityEntity deal : deals) {
            deal.setContactId(targetContactId);
            opportunityRepository.save(deal);
        }
    }
}
