package com.callos.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ContactServiceTest {

    private final ContactRepository contactRepo = mock(ContactRepository.class);
    private final ContactPhoneRepository phoneRepo = mock(ContactPhoneRepository.class);
    private final ContactNoteRepository noteRepo = mock(ContactNoteRepository.class);
    private final FollowUpRepository followUpRepo = mock(FollowUpRepository.class);
    private final ContactActivityEventRepository activityRepo = mock(ContactActivityEventRepository.class);
    private final CallEventRepository callRepo = mock(CallEventRepository.class);
    private final LeadStatusService leadStatusService = mock(LeadStatusService.class);
    private final MembershipRepository membershipRepo = mock(MembershipRepository.class);
    private final UserRepository userRepo = mock(UserRepository.class);
    private final OrganizationRepository orgRepo = mock(OrganizationRepository.class);
    private final TenantAccessService tenantAccessService =
            new TenantAccessService(membershipRepo, orgRepo);
    private final AuditService auditService = mock(AuditService.class);

    private final ContactService service = new ContactService(
            contactRepo,
            phoneRepo,
            noteRepo,
            followUpRepo,
            activityRepo,
            callRepo,
            leadStatusService,
            membershipRepo,
            userRepo,
            tenantAccessService,
            auditService,
            new ObjectMapper());

    private AuthenticatedPrincipal principal(UUID userId, UUID orgId, OrganizationRole role) {
        return new AuthenticatedPrincipal(
                userId,
                "user@example.com",
                "User",
                orgId,
                UUID.randomUUID(),
                role,
                RolePermissionPolicy.capabilitiesFor(role),
                null,
                Set.of());
    }

    @Test
    void rejectsSelfMergeAndNotesWithoutTarget() {
        UUID orgId = UUID.randomUUID();
        UUID contactId = UUID.randomUUID();
        AuthenticatedPrincipal owner = principal(UUID.randomUUID(), orgId, OrganizationRole.OWNER);

        assertThatThrownBy(() -> service.mergeContacts(owner, contactId, contactId, "Dup", "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_MERGE"));

        assertThatThrownBy(() -> service.addNote(
                owner, new ContactService.AddNoteCommand(null, null, "Note text"), "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("MISSING_NOTE_TARGET"));
    }

    @Test
    void blocksEmployeeFromReassigningContactOwnership() {
        UUID orgId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();
        UUID otherEmpId = UUID.randomUUID();
        UUID contactId = UUID.randomUUID();

        OrganizationEntity org = new OrganizationEntity(
                orgId, "ORG-123456", "Acme", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE", Instant.now(), Instant.now());
        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org));

        ContactEntity existing = new ContactEntity(
                contactId, orgId, empId, "Client A", "9876543210", "+919876543210",
                null, null, null, "NEW", "[]", "{}", Instant.now(), Instant.now());
        when(contactRepo.findByIdAndOrganizationId(contactId, orgId)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.updateContact(
                principal(empId, orgId, OrganizationRole.EMPLOYEE),
                contactId,
                new ContactService.UpdateContactCommand(
                        null, null, null, null, null, null, otherEmpId, null, null),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
