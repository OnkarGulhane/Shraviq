package com.callos.platform.crm;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactNoteRepository extends JpaRepository<ContactNoteEntity, UUID> {

    List<ContactNoteEntity> findByOrganizationIdAndContactIdOrderByCreatedAtDesc(
            UUID organizationId, UUID contactId);

    List<ContactNoteEntity> findByOrganizationIdAndCallEventIdOrderByCreatedAtDesc(
            UUID organizationId, UUID callEventId);
}
