package com.callos.platform.crm;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactPhoneRepository extends JpaRepository<ContactPhoneEntity, UUID> {

    List<ContactPhoneEntity> findByOrganizationIdAndContactIdOrderByIsPrimaryDescCreatedAtAsc(
            UUID organizationId, UUID contactId);

    List<ContactPhoneEntity> findByOrganizationIdAndPhoneNormalizedOrderByCreatedAtAsc(
            UUID organizationId, String phoneNormalized);

    List<ContactPhoneEntity> findByOrganizationIdAndPhoneNormalizedIn(
            UUID organizationId, Collection<String> normalizedNumbers);

    void deleteByOrganizationIdAndContactId(UUID organizationId, UUID contactId);
}
