package com.callos.platform.crm;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactActivityEventRepository
        extends JpaRepository<ContactActivityEventEntity, UUID> {

    List<ContactActivityEventEntity> findByOrganizationIdAndContactIdOrderByCreatedAtDesc(
            UUID organizationId, UUID contactId);
}
