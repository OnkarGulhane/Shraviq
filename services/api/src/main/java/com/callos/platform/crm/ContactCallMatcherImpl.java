package com.callos.platform.crm;

import com.callos.platform.calls.CallContactMatcher;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Matches synced Android calls to existing unmerged organization contacts by normalized E.164 phone (CRM-004).
 */
@Component
public class ContactCallMatcherImpl implements CallContactMatcher {

    private final ContactPhoneRepository phoneRepository;
    private final ContactRepository contactRepository;

    public ContactCallMatcherImpl(
            ContactPhoneRepository phoneRepository, ContactRepository contactRepository) {
        this.phoneRepository = phoneRepository;
        this.contactRepository = contactRepository;
    }

    @Override
    public Optional<MatchedContactSummary> findMatchForPhone(
            UUID organizationId, String phoneNormalized) {
        if (phoneNormalized == null || phoneNormalized.isBlank()) {
            return Optional.empty();
        }
        List<ContactPhoneEntity> matches =
                phoneRepository.findByOrganizationIdAndPhoneNormalizedOrderByCreatedAtAsc(
                        organizationId, phoneNormalized);
        for (ContactPhoneEntity phone : matches) {
            Optional<ContactEntity> contact =
                    contactRepository.findByIdAndOrganizationId(phone.getContactId(), organizationId);
            if (contact.isPresent() && !contact.get().isMerged()) {
                ContactEntity entity = contact.get();
                return Optional.of(
                        new MatchedContactSummary(
                                entity.getId(), entity.getFullName(), entity.getLeadStatus()));
            }
        }
        return Optional.empty();
    }
}
