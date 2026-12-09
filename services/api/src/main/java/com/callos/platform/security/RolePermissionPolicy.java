package com.callos.platform.security;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Single source of truth mapping {@link OrganizationRole} to approved {@link Capability} sets
 * per Phase 0 sign-off (TBD-009).
 */
public final class RolePermissionPolicy {

    private static final Map<OrganizationRole, Set<Capability>> ROLE_MAP;

    static {
        Map<OrganizationRole, Set<Capability>> map = new EnumMap<>(OrganizationRole.class);

        map.put(OrganizationRole.OWNER, EnumSet.allOf(Capability.class));

        EnumSet<Capability> adminCaps = EnumSet.allOf(Capability.class);
        adminCaps.remove(Capability.BILLING_MANAGE);
        map.put(OrganizationRole.ADMIN, Set.copyOf(adminCaps));

        map.put(
                OrganizationRole.MANAGER,
                Set.copyOf(EnumSet.of(
                        Capability.CALLS_READ_OWN,
                        Capability.CALLS_READ_TEAM,
                        Capability.RECORDINGS_READ,
                        Capability.RECORDINGS_PLAY,
                        Capability.TRANSCRIPTS_READ,
                        Capability.TRANSCRIPTS_CREATE,
                        Capability.CONTACTS_MANAGE,
                        Capability.FOLLOWUPS_MANAGE,
                        Capability.OPPORTUNITIES_MANAGE,
                        Capability.REPORTS_READ,
                        Capability.EXPORTS_CREATE)));

        map.put(
                OrganizationRole.EMPLOYEE,
                Set.copyOf(EnumSet.of(
                        Capability.CALLS_READ_OWN,
                        Capability.RECORDINGS_READ,
                        Capability.RECORDINGS_PLAY,
                        Capability.TRANSCRIPTS_READ,
                        Capability.TRANSCRIPTS_CREATE,
                        Capability.CONTACTS_MANAGE,
                        Capability.FOLLOWUPS_MANAGE,
                        Capability.OPPORTUNITIES_MANAGE,
                        Capability.REPORTS_READ,
                        Capability.EXPORTS_CREATE)));

        map.put(
                OrganizationRole.BILLING_USER,
                Set.copyOf(EnumSet.of(Capability.BILLING_MANAGE, Capability.EXPORTS_CREATE)));

        ROLE_MAP = Map.copyOf(map);
    }

    private RolePermissionPolicy() {}

    public static Set<Capability> capabilitiesFor(OrganizationRole role) {
        if (role == null) {
            return Set.of();
        }
        return ROLE_MAP.getOrDefault(role, Set.of());
    }
}
