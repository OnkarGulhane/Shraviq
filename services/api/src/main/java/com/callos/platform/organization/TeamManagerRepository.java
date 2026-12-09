package com.callos.platform.organization;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamManagerRepository
        extends JpaRepository<TeamManagerEntity, TeamManagerEntity.TeamManagerId> {

    List<TeamManagerEntity> findByIdMembershipId(UUID membershipId);

    List<TeamManagerEntity> findByIdMembershipIdIn(Collection<UUID> membershipIds);

    void deleteByIdMembershipId(UUID membershipId);
}
