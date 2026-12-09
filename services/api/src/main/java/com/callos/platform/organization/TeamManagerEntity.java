package com.callos.platform.organization;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "team_managers")
public class TeamManagerEntity {

    @EmbeddedId
    private TeamManagerId id;

    protected TeamManagerEntity() {}

    public TeamManagerEntity(UUID teamId, UUID membershipId) {
        this.id = new TeamManagerId(teamId, membershipId);
    }

    public TeamManagerId getId() {
        return id;
    }

    @Embeddable
    public static class TeamManagerId implements Serializable {

        private static final long serialVersionUID = 1L;

        @Column(name = "team_id", nullable = false)
        private UUID teamId;

        @Column(name = "membership_id", nullable = false)
        private UUID membershipId;

        protected TeamManagerId() {}

        public TeamManagerId(UUID teamId, UUID membershipId) {
            this.teamId = teamId;
            this.membershipId = membershipId;
        }

        public UUID getTeamId() {
            return teamId;
        }

        public UUID getMembershipId() {
            return membershipId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof TeamManagerId that)) {
                return false;
            }
            return Objects.equals(teamId, that.teamId)
                    && Objects.equals(membershipId, that.membershipId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(teamId, membershipId);
        }
    }
}
