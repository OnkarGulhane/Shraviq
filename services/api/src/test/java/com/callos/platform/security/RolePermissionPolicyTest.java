package com.callos.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class RolePermissionPolicyTest {

    @Test
    void ownerHasAllCapabilitiesAndAdminExcludesBilling() {
        Set<Capability> ownerCaps = RolePermissionPolicy.capabilitiesFor(OrganizationRole.OWNER);
        Set<Capability> adminCaps = RolePermissionPolicy.capabilitiesFor(OrganizationRole.ADMIN);

        assertThat(ownerCaps).contains(Capability.values());
        assertThat(adminCaps)
                .contains(Capability.MEMBERS_MANAGE, Capability.SETTINGS_MANAGE, Capability.AUDIT_READ)
                .doesNotContain(Capability.BILLING_MANAGE);
    }

    @Test
    void managerEmployeeAndBillingScopesMatchApprovedMatrix() {
        Set<Capability> managerCaps = RolePermissionPolicy.capabilitiesFor(OrganizationRole.MANAGER);
        Set<Capability> employeeCaps = RolePermissionPolicy.capabilitiesFor(OrganizationRole.EMPLOYEE);
        Set<Capability> billingCaps = RolePermissionPolicy.capabilitiesFor(OrganizationRole.BILLING_USER);

        assertThat(managerCaps)
                .contains(Capability.CALLS_READ_TEAM, Capability.REPORTS_READ, Capability.OPPORTUNITIES_MANAGE)
                .doesNotContain(
                        Capability.CALLS_READ_ORGANIZATION,
                        Capability.MEMBERS_MANAGE,
                        Capability.AUDIT_READ,
                        Capability.BILLING_MANAGE);

        assertThat(employeeCaps)
                .contains(
                        Capability.CALLS_READ_OWN,
                        Capability.RECORDINGS_PLAY,
                        Capability.CONTACTS_MANAGE,
                        Capability.REPORTS_READ)
                .doesNotContain(
                        Capability.CALLS_READ_TEAM,
                        Capability.CALLS_READ_ORGANIZATION,
                        Capability.MEMBERS_MANAGE,
                        Capability.AUDIT_READ);

        assertThat(billingCaps)
                .containsExactlyInAnyOrder(Capability.BILLING_MANAGE, Capability.EXPORTS_CREATE);
        assertThat(RolePermissionPolicy.capabilitiesFor(null)).isEmpty();
    }
}
