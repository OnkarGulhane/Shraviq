package com.callos.platform.crm;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ContactRepository
        extends JpaRepository<ContactEntity, UUID>, JpaSpecificationExecutor<ContactEntity> {

    Optional<ContactEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<ContactEntity> findByOrganizationIdAndMergedIntoContactIdIsNullAndEmailIgnoreCase(
            UUID organizationId, String email);

    List<ContactEntity> findByOrganizationIdAndMergedIntoContactIdIsNullAndIdIn(
            UUID organizationId, Collection<UUID> ids);
}
