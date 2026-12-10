package com.callos.platform.crm;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.calls.PhoneNumberUtils;
import com.callos.platform.events.PlatformBusinessEvent;
import com.callos.platform.events.PlatformEventPublisher;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TenantAccessService.ScopeContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages CRM Contacts, normalized E.164 phone numbers, call auto-matching, duplicate detection,
 * audited contact merging, timestamped notes, and chronological contact timelines (CRM-001..012).
 */
@Service
public class ContactService {

    private static final Set<String> ALLOWED_SORT_FIELDS =
            Set.of("updatedAt", "createdAt", "fullName", "leadStatus", "company");
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<Map<String, String>> STRING_MAP_TYPE = new TypeReference<>() {};

    private final ContactRepository contactRepository;
    private final ContactPhoneRepository phoneRepository;
    private final ContactNoteRepository noteRepository;
    private final FollowUpRepository followUpRepository;
    private final ContactActivityEventRepository activityRepository;
    private final CallEventRepository callEventRepository;
    private final LeadStatusService leadStatusService;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final TenantAccessService tenantAccessService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final ContactDealsPort dealsPort;
    private final PlatformEventPublisher eventPublisher;

    public ContactService(
            ContactRepository contactRepository,
            ContactPhoneRepository phoneRepository,
            ContactNoteRepository noteRepository,
            FollowUpRepository followUpRepository,
            ContactActivityEventRepository activityRepository,
            CallEventRepository callEventRepository,
            LeadStatusService leadStatusService,
            MembershipRepository membershipRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this(
                contactRepository,
                phoneRepository,
                noteRepository,
                followUpRepository,
                activityRepository,
                callEventRepository,
                leadStatusService,
                membershipRepository,
                userRepository,
                tenantAccessService,
                auditService,
                objectMapper,
                null,
                PlatformEventPublisher.noop());
    }

    public ContactService(
            ContactRepository contactRepository,
            ContactPhoneRepository phoneRepository,
            ContactNoteRepository noteRepository,
            FollowUpRepository followUpRepository,
            ContactActivityEventRepository activityRepository,
            CallEventRepository callEventRepository,
            LeadStatusService leadStatusService,
            MembershipRepository membershipRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            AuditService auditService,
            ObjectMapper objectMapper,
            ContactDealsPort dealsPort) {
        this(
                contactRepository,
                phoneRepository,
                noteRepository,
                followUpRepository,
                activityRepository,
                callEventRepository,
                leadStatusService,
                membershipRepository,
                userRepository,
                tenantAccessService,
                auditService,
                objectMapper,
                dealsPort,
                PlatformEventPublisher.noop());
    }

    @Autowired
    public ContactService(
            ContactRepository contactRepository,
            ContactPhoneRepository phoneRepository,
            ContactNoteRepository noteRepository,
            FollowUpRepository followUpRepository,
            ContactActivityEventRepository activityRepository,
            CallEventRepository callEventRepository,
            LeadStatusService leadStatusService,
            MembershipRepository membershipRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            AuditService auditService,
            ObjectMapper objectMapper,
            ContactDealsPort dealsPort,
            PlatformEventPublisher eventPublisher) {
        this.contactRepository = contactRepository;
        this.phoneRepository = phoneRepository;
        this.noteRepository = noteRepository;
        this.followUpRepository = followUpRepository;
        this.activityRepository = activityRepository;
        this.callEventRepository = callEventRepository;
        this.leadStatusService = leadStatusService;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.tenantAccessService = tenantAccessService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.dealsPort = dealsPort;
        this.eventPublisher = eventPublisher != null ? eventPublisher : PlatformEventPublisher.noop();
    }

    @Transactional(readOnly = true)
    public ContactsPageResponse listContacts(
            AuthenticatedPrincipal principal,
            String search,
            UUID ownerUserId,
            String leadStatus,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.CONTACTS_MANAGE, ownerUserId);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);

        Sort sort = buildSafeSort(sortBy, sortDir);
        int boundedPage = Math.max(0, page);
        int boundedSize = Math.min(Math.max(1, size), 100);

        Specification<ContactEntity> spec =
                buildContactSpec(org.getId(), scope, search, ownerUserId, leadStatus);
        Page<ContactEntity> result =
                contactRepository.findAll(spec, PageRequest.of(boundedPage, boundedSize, sort));

        List<ContactEntity> rows = result.getContent();
        Map<UUID, UserEntity> ownersById = loadUsersById(
                rows.stream().map(ContactEntity::getOwnerUserId).filter(Objects::nonNull).collect(Collectors.toSet()));

        List<ContactSummaryView> items = rows.stream()
                .map(c -> toSummaryView(c, ownersById.get(c.getOwnerUserId()), maskNumbers))
                .toList();

        return new ContactsPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                maskNumbers);
    }

    @Transactional
    public ContactDetailView createContact(
            AuthenticatedPrincipal principal, CreateContactCommand cmd, String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.CONTACTS_MANAGE, cmd.ownerUserId());
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        UUID resolvedOwnerId = cmd.ownerUserId() != null ? cmd.ownerUserId() : principal.userId();
        validateActiveOrgMember(orgId, resolvedOwnerId);
        tenantAccessService.enforceOwnerAccess(scope, resolvedOwnerId, "contact owner");

        String validatedLeadStatus =
                leadStatusService.resolveAndValidateCode(orgId, cmd.leadStatus());

        List<NormalizedPhoneInput> normalizedPhones = sanitizeAndNormalizePhones(cmd.phones());
        NormalizedPhoneInput primary = normalizedPhones.stream()
                .filter(NormalizedPhoneInput::isPrimary)
                .findFirst()
                .orElse(normalizedPhones.isEmpty() ? null : normalizedPhones.get(0));

        Instant now = Instant.now();
        UUID contactId = UUID.randomUUID();
        ContactEntity contact = new ContactEntity(
                contactId,
                orgId,
                resolvedOwnerId,
                cmd.fullName().trim(),
                primary != null ? primary.original() : null,
                primary != null ? primary.normalized() : null,
                trimToNull(cmd.email(), 255),
                trimToNull(cmd.company(), 160),
                trimToNull(cmd.source(), 80),
                validatedLeadStatus,
                writeJson(sanitizeTags(cmd.tags())),
                writeJson(sanitizeCustomFields(cmd.customFields())),
                now,
                now);
        contactRepository.save(contact);

        savePhoneRows(orgId, contactId, normalizedPhones, now);
        autoLinkMatchingCalls(orgId, contact, normalizedPhones);

        if (cmd.linkCallEventId() != null) {
            linkSpecificCallInternal(principal, cmd.linkCallEventId(), contact, ipAddress);
        }

        recordActivity(
                orgId,
                contactId,
                principal.userId(),
                "CONTACT_CREATED",
                "Contact created (" + validatedLeadStatus + ")",
                Map.of("leadStatus", validatedLeadStatus, "ownerUserId", resolvedOwnerId.toString()),
                now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "CONTACT_CREATED",
                "Contact",
                contactId.toString(),
                Map.of("fullName", contact.getFullName(), "leadStatus", validatedLeadStatus),
                ipAddress);

        return buildDetailView(org, principal, contact);
    }

    @Transactional(readOnly = true)
    public ContactDetailView getContactDetail(AuthenticatedPrincipal principal, UUID contactId) {
        ScopeContext scope =
                tenantAccessService.resolveCrmScope(principal, Capability.CONTACTS_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        ContactEntity contact = resolveUnmergedOrSurvivor(orgId, contactId);
        tenantAccessService.enforceOwnerAccess(scope, contact.getOwnerUserId(), "contact");
        return buildDetailView(org, principal, contact);
    }

    @Transactional
    public ContactDetailView updateContact(
            AuthenticatedPrincipal principal,
            UUID contactId,
            UpdateContactCommand cmd,
            String ipAddress) {
        ScopeContext scope =
                tenantAccessService.resolveCrmScope(principal, Capability.CONTACTS_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        ContactEntity contact = contactRepository
                .findByIdAndOrganizationId(contactId, orgId)
                .filter(c -> !c.isMerged())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", "Contact not found"));

        tenantAccessService.enforceOwnerAccess(scope, contact.getOwnerUserId(), "contact");

        Instant now = Instant.now();
        String previousName = contact.getFullName();
        String previousLeadStatus = contact.getLeadStatus();
        UUID previousOwner = contact.getOwnerUserId();

        if (cmd.fullName() != null && !cmd.fullName().isBlank()) {
            contact.setFullName(cmd.fullName().trim());
        }
        if (cmd.email() != null) {
            contact.setEmail(trimToNull(cmd.email(), 255));
        }
        if (cmd.company() != null) {
            contact.setCompany(trimToNull(cmd.company(), 160));
        }
        if (cmd.source() != null) {
            contact.setSource(trimToNull(cmd.source(), 80));
        }
        if (cmd.tags() != null) {
            contact.setTagsJson(writeJson(sanitizeTags(cmd.tags())));
        }
        if (cmd.customFields() != null) {
            contact.setCustomFieldsJson(writeJson(sanitizeCustomFields(cmd.customFields())));
        }

        if (cmd.phones() != null) {
            List<NormalizedPhoneInput> normalizedPhones = sanitizeAndNormalizePhones(cmd.phones());
            phoneRepository.deleteByOrganizationIdAndContactId(orgId, contactId);
            savePhoneRows(orgId, contactId, normalizedPhones, now);
            NormalizedPhoneInput primary = normalizedPhones.stream()
                    .filter(NormalizedPhoneInput::isPrimary)
                    .findFirst()
                    .orElse(normalizedPhones.isEmpty() ? null : normalizedPhones.get(0));
            contact.setPrimaryPhoneOriginal(primary != null ? primary.original() : null);
            contact.setPrimaryPhoneNormalized(primary != null ? primary.normalized() : null);
            autoLinkMatchingCalls(orgId, contact, normalizedPhones);
        }

        if (cmd.ownerUserId() != null && !cmd.ownerUserId().equals(previousOwner)) {
            if (!principal.hasCapability(Capability.CALLS_READ_ORGANIZATION)
                    && !principal.hasCapability(Capability.CALLS_READ_TEAM)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "Only Manager, Admin, or Owner may reassign contact ownership");
            }
            validateActiveOrgMember(orgId, cmd.ownerUserId());
            tenantAccessService.enforceOwnerAccess(scope, cmd.ownerUserId(), "target contact owner");
            contact.setOwnerUserId(cmd.ownerUserId());
            recordActivity(
                    orgId,
                    contactId,
                    principal.userId(),
                    "OWNER_CHANGED",
                    "Contact owner updated",
                    Map.of(
                            "previousOwnerId", previousOwner != null ? previousOwner.toString() : "",
                            "newOwnerId", cmd.ownerUserId().toString()),
                    now);
            auditService.record(
                    orgId,
                    principal.userId(),
                    principal.email(),
                    "CONTACT_OWNER_CHANGED",
                    "Contact",
                    contactId.toString(),
                    Map.of("newOwnerUserId", cmd.ownerUserId().toString()),
                    ipAddress);
        }

        if (cmd.leadStatus() != null && !cmd.leadStatus().isBlank()) {
            String nextStatus = leadStatusService.resolveAndValidateCode(orgId, cmd.leadStatus());
            if (!nextStatus.equals(previousLeadStatus)) {
                contact.setLeadStatus(nextStatus);
                recordActivity(
                        orgId,
                        contactId,
                        principal.userId(),
                        "LEAD_STATUS_CHANGED",
                        "Lead status changed from " + previousLeadStatus + " to " + nextStatus,
                        Map.of("previousLeadStatus", previousLeadStatus, "newLeadStatus", nextStatus),
                        now);
                auditService.record(
                        orgId,
                        principal.userId(),
                        principal.email(),
                        "CONTACT_LEAD_STATUS_CHANGED",
                        "Contact",
                        contactId.toString(),
                        Map.of("from", previousLeadStatus, "to", nextStatus),
                        ipAddress);
                eventPublisher.publish(new PlatformBusinessEvent(
                        orgId,
                        "lead.status_changed",
                        "Contact",
                        contactId,
                        principal.userId(),
                        Map.of(
                                "contactId", contactId.toString(),
                                "previousLeadStatus", previousLeadStatus,
                                "newLeadStatus", nextStatus),
                        now));
            }
        }

        contact.setUpdatedAt(now);
        contactRepository.save(contact);

        if (!previousName.equals(contact.getFullName())
                || !previousLeadStatus.equals(contact.getLeadStatus())) {
            syncSnapshotsOnLinkedCalls(orgId, contact, now);
        }

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "CONTACT_UPDATED",
                "Contact",
                contactId.toString(),
                Map.of("fullName", contact.getFullName()),
                ipAddress);

        return buildDetailView(org, principal, contact);
    }

    @Transactional
    public ContactDetailView mergeContacts(
            AuthenticatedPrincipal principal,
            UUID targetContactId,
            UUID sourceContactId,
            String reason,
            String ipAddress) {
        if (targetContactId.equals(sourceContactId)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_MERGE", "Cannot merge a contact with itself");
        }
        ScopeContext scope =
                tenantAccessService.resolveCrmScope(principal, Capability.CONTACTS_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        ContactEntity target = contactRepository
                .findByIdAndOrganizationId(targetContactId, orgId)
                .filter(c -> !c.isMerged())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", "Target contact not found"));
        ContactEntity source = contactRepository
                .findByIdAndOrganizationId(sourceContactId, orgId)
                .filter(c -> !c.isMerged())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", "Source contact not found"));

        tenantAccessService.enforceOwnerAccess(scope, target.getOwnerUserId(), "target contact");
        tenantAccessService.enforceOwnerAccess(scope, source.getOwnerUserId(), "source contact");

        Instant now = Instant.now();

        Set<String> targetPhonesNormalized = phoneRepository
                .findByOrganizationIdAndContactIdOrderByIsPrimaryDescCreatedAtAsc(orgId, targetContactId)
                .stream()
                .map(p -> p.getPhoneNormalized() != null ? p.getPhoneNormalized() : p.getPhoneOriginal())
                .collect(Collectors.toSet());

        List<ContactPhoneEntity> sourcePhones = phoneRepository
                .findByOrganizationIdAndContactIdOrderByIsPrimaryDescCreatedAtAsc(orgId, sourceContactId);
        for (ContactPhoneEntity sp : sourcePhones) {
            String key = sp.getPhoneNormalized() != null ? sp.getPhoneNormalized() : sp.getPhoneOriginal();
            if (!targetPhonesNormalized.contains(key)) {
                sp.setContactId(targetContactId);
                sp.setPrimary(target.getPrimaryPhoneOriginal() == null);
                phoneRepository.save(sp);
                targetPhonesNormalized.add(key);
                if (target.getPrimaryPhoneOriginal() == null) {
                    target.setPrimaryPhoneOriginal(sp.getPhoneOriginal());
                    target.setPrimaryPhoneNormalized(sp.getPhoneNormalized());
                }
            }
        }

        Set<String> mergedTags = new LinkedHashSet<>(readTags(target.getTagsJson()));
        mergedTags.addAll(readTags(source.getTagsJson()));
        target.setTagsJson(writeJson(List.copyOf(mergedTags)));

        Map<String, String> mergedFields = new LinkedHashMap<>(readCustomFields(target.getCustomFieldsJson()));
        readCustomFields(source.getCustomFieldsJson()).forEach(mergedFields::putIfAbsent);
        target.setCustomFieldsJson(writeJson(mergedFields));
        if (target.getEmail() == null && source.getEmail() != null) {
            target.setEmail(source.getEmail());
        }
        if (target.getCompany() == null && source.getCompany() != null) {
            target.setCompany(source.getCompany());
        }
        target.setUpdatedAt(now);
        contactRepository.save(target);

        List<CallEventEntity> sourceCalls =
                callEventRepository.findByOrganizationIdAndContactId(orgId, sourceContactId);
        for (CallEventEntity call : sourceCalls) {
            call.setContactId(targetContactId);
            call.setContactNameSnapshot(target.getFullName());
            call.setLeadStatus(target.getLeadStatus());
            call.setUpdatedAt(now);
            callEventRepository.save(call);
        }

        for (ContactNoteEntity note :
                noteRepository.findByOrganizationIdAndContactIdOrderByCreatedAtDesc(orgId, sourceContactId)) {
            note.setContactId(targetContactId);
            noteRepository.save(note);
        }

        for (FollowUpEntity fu :
                followUpRepository.findByOrganizationIdAndContactIdOrderByDueAtDesc(orgId, sourceContactId)) {
            fu.setContactId(targetContactId);
            fu.setUpdatedAt(now);
            followUpRepository.save(fu);
        }

        for (ContactActivityEventEntity evt :
                activityRepository.findByOrganizationIdAndContactIdOrderByCreatedAtDesc(orgId, sourceContactId)) {
            evt.setContactId(targetContactId);
            activityRepository.save(evt);
        }

        if (dealsPort != null) {
            dealsPort.reassignDeals(orgId, sourceContactId, targetContactId);
        }

        source.setMergedIntoContactId(targetContactId);
        source.setMergedAt(now);
        source.setMergedByUserId(principal.userId());
        source.setUpdatedAt(now);
        contactRepository.save(source);

        String mergeReason = (reason == null || reason.isBlank()) ? "Duplicate contact merged" : reason.trim();
        recordActivity(
                orgId,
                targetContactId,
                principal.userId(),
                "CONTACT_MERGED",
                "Merged contact " + source.getFullName() + " into " + target.getFullName(),
                Map.of("sourceContactId", sourceContactId.toString(), "reason", mergeReason),
                now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "CONTACT_MERGED",
                "Contact",
                targetContactId.toString(),
                Map.of("sourceContactId", sourceContactId.toString(), "reason", mergeReason),
                ipAddress);

        return buildDetailView(org, principal, target);
    }

    @Transactional
    public void linkCallToContact(
            AuthenticatedPrincipal principal, UUID callEventId, UUID contactId, String ipAddress) {
        ScopeContext callScope = tenantAccessService.resolveCallScope(principal, null);
        ScopeContext crmScope =
                tenantAccessService.resolveCrmScope(principal, Capability.CONTACTS_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();

        CallEventEntity call = callEventRepository
                .findByIdAndOrganizationId(callEventId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Call record not found"));
        tenantAccessService.enforceOwnerAccess(callScope, call.getEmployeeUserId(), "call record");

        ContactEntity contact = contactRepository
                .findByIdAndOrganizationId(contactId, orgId)
                .filter(c -> !c.isMerged())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", "Contact not found"));
        tenantAccessService.enforceOwnerAccess(crmScope, contact.getOwnerUserId(), "contact");

        linkSpecificCallInternal(principal, callEventId, contact, ipAddress);
    }

    @Transactional
    public void updateCallLeadStatus(
            AuthenticatedPrincipal principal, UUID callEventId, String leadStatusCode, String ipAddress) {
        ScopeContext callScope = tenantAccessService.resolveCallScope(principal, null);
        if (!principal.hasCapability(Capability.CONTACTS_MANAGE)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Missing contacts.manage permission");
        }
        UUID orgId = principal.activeOrganizationId();
        CallEventEntity call = callEventRepository
                .findByIdAndOrganizationId(callEventId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Call record not found"));
        tenantAccessService.enforceOwnerAccess(callScope, call.getEmployeeUserId(), "call record");

        String validatedStatus = leadStatusService.resolveAndValidateCode(orgId, leadStatusCode);
        String prevCallStatus = call.getLeadStatus();
        Instant now = Instant.now();
        call.setLeadStatus(validatedStatus);
        call.setUpdatedAt(now);
        callEventRepository.save(call);

        if (call.getContactId() != null) {
            contactRepository.findByIdAndOrganizationId(call.getContactId(), orgId)
                    .filter(c -> !c.isMerged())
                    .ifPresent(contact -> {
                        String prevContactStatus = contact.getLeadStatus();
                        if (!validatedStatus.equals(prevContactStatus)) {
                            contact.setLeadStatus(validatedStatus);
                            contact.setUpdatedAt(now);
                            contactRepository.save(contact);
                            syncSnapshotsOnLinkedCalls(orgId, contact, now);
                            recordActivity(
                                    orgId,
                                    contact.getId(),
                                    principal.userId(),
                                    "LEAD_STATUS_CHANGED",
                                    "Lead status changed from " + prevContactStatus + " to " + validatedStatus,
                                    Map.of(
                                            "previousLeadStatus", prevContactStatus,
                                            "newLeadStatus", validatedStatus,
                                            "callEventId", callEventId.toString()),
                                    now);
                        }
                    });
        }

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "CALL_LEAD_STATUS_UPDATED",
                "CallEvent",
                callEventId.toString(),
                Map.of(
                        "from", prevCallStatus != null ? prevCallStatus : "",
                        "to", validatedStatus),
                ipAddress);
        eventPublisher.publish(new PlatformBusinessEvent(
                orgId,
                "lead.status_changed",
                "CallEvent",
                callEventId,
                principal.userId(),
                Map.of(
                        "callEventId", callEventId.toString(),
                        "previousLeadStatus", prevCallStatus != null ? prevCallStatus : "",
                        "newLeadStatus", validatedStatus),
                now));
        eventPublisher.publish(new PlatformBusinessEvent(
                orgId,
                "call.updated",
                "CallEvent",
                callEventId,
                principal.userId(),
                Map.of(
                        "callEventId", callEventId.toString(),
                        "updateType", "LEAD_STATUS",
                        "leadStatus", validatedStatus),
                now));
    }

    @Transactional
    public NoteView addNote(
            AuthenticatedPrincipal principal, AddNoteCommand cmd, String ipAddress) {
        if (!principal.hasCapability(Capability.CONTACTS_MANAGE)
                && !principal.hasCapability(Capability.CALLS_READ_OWN)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Not allowed to add notes");
        }
        if (cmd.contactId() == null && cmd.callEventId() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "MISSING_NOTE_TARGET",
                    "Note must reference either a contactId or callEventId");
        }
        UUID orgId = principal.activeOrganizationId();
        UUID resolvedContactId = cmd.contactId();

        if (cmd.callEventId() != null) {
            ScopeContext callScope = tenantAccessService.resolveCallScope(principal, null);
            CallEventEntity call = callEventRepository
                    .findByIdAndOrganizationId(cmd.callEventId(), orgId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Call record not found"));
            tenantAccessService.enforceOwnerAccess(callScope, call.getEmployeeUserId(), "call record");
            if (resolvedContactId == null && call.getContactId() != null) {
                resolvedContactId = call.getContactId();
            }
            String preview = cmd.body().trim();
            call.setNotesPreview(preview.length() <= 500 ? preview : preview.substring(0, 500));
            call.setUpdatedAt(Instant.now());
            callEventRepository.save(call);
            eventPublisher.publish(new PlatformBusinessEvent(
                    orgId,
                    "call.updated",
                    "CallEvent",
                    cmd.callEventId(),
                    principal.userId(),
                    Map.of("callEventId", cmd.callEventId().toString(), "updateType", "NOTE"),
                    call.getUpdatedAt()));
        }

        if (resolvedContactId != null) {
            ScopeContext crmScope =
                    tenantAccessService.resolveCrmScope(principal, Capability.CONTACTS_MANAGE, null);
            ContactEntity contact = resolveUnmergedOrSurvivor(orgId, resolvedContactId);
            tenantAccessService.enforceOwnerAccess(crmScope, contact.getOwnerUserId(), "contact");
            resolvedContactId = contact.getId();
        }

        Instant now = Instant.now();
        ContactNoteEntity note = new ContactNoteEntity(
                UUID.randomUUID(),
                orgId,
                resolvedContactId,
                cmd.callEventId(),
                principal.userId(),
                cmd.body().trim(),
                now,
                now);
        noteRepository.save(note);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "CRM_NOTE_ADDED",
                resolvedContactId != null ? "Contact" : "CallEvent",
                (resolvedContactId != null ? resolvedContactId : cmd.callEventId()).toString(),
                Map.of("hasCallLink", cmd.callEventId() != null),
                ipAddress);

        return new NoteView(
                note.getId(),
                note.getContactId(),
                note.getCallEventId(),
                principal.userId(),
                principal.fullName(),
                note.getBody(),
                note.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<NoteView> listCallNotes(AuthenticatedPrincipal principal, UUID callEventId) {
        ScopeContext callScope = tenantAccessService.resolveCallScope(principal, null);
        UUID orgId = principal.activeOrganizationId();
        CallEventEntity call = callEventRepository
                .findByIdAndOrganizationId(callEventId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Call record not found"));
        tenantAccessService.enforceOwnerAccess(callScope, call.getEmployeeUserId(), "call record");

        List<ContactNoteEntity> notes =
                noteRepository.findByOrganizationIdAndCallEventIdOrderByCreatedAtDesc(orgId, callEventId);
        Map<UUID, UserEntity> authors = loadUsersById(
                notes.stream().map(ContactNoteEntity::getAuthorUserId).collect(Collectors.toSet()));
        return notes.stream()
                .map(n -> {
                    UserEntity author = authors.get(n.getAuthorUserId());
                    return new NoteView(
                            n.getId(),
                            n.getContactId(),
                            n.getCallEventId(),
                            n.getAuthorUserId(),
                            author != null ? author.getFullName() : "",
                            n.getBody(),
                            n.getCreatedAt());
                })
                .toList();
    }

    private void linkSpecificCallInternal(
            AuthenticatedPrincipal principal,
            UUID callEventId,
            ContactEntity contact,
            String ipAddress) {
        UUID orgId = principal.activeOrganizationId();
        CallEventEntity call = callEventRepository
                .findByIdAndOrganizationId(callEventId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Call record not found"));
        Instant now = Instant.now();
        call.setContactId(contact.getId());
        call.setContactNameSnapshot(contact.getFullName());
        call.setLeadStatus(contact.getLeadStatus());
        callEventRepository
                .findById(call.getId())
                .ifPresent(unused -> {
                    call.setUpdatedAt(now);
                    callEventRepository.save(call);
                });

        recordActivity(
                orgId,
                contact.getId(),
                principal.userId(),
                "CALL_LINKED",
                "Linked call (" + call.getCallType().name() + ") to contact",
                Map.of("callEventId", callEventId.toString()),
                now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "CALL_CONTACT_LINKED",
                "CallEvent",
                callEventId.toString(),
                Map.of("contactId", contact.getId().toString()),
                ipAddress);
        eventPublisher.publish(new PlatformBusinessEvent(
                orgId,
                "call.updated",
                "CallEvent",
                callEventId,
                principal.userId(),
                Map.of(
                        "callEventId", callEventId.toString(),
                        "updateType", "CONTACT_LINKED",
                        "contactId", contact.getId().toString()),
                now));
    }

    private ContactDetailView buildDetailView(
            OrganizationEntity org, AuthenticatedPrincipal principal, ContactEntity contact) {
        UUID orgId = org.getId();
        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);

        List<ContactPhoneEntity> phoneRows = phoneRepository
                .findByOrganizationIdAndContactIdOrderByIsPrimaryDescCreatedAtAsc(orgId, contact.getId());
        List<ContactPhoneView> phoneViews = phoneRows.stream()
                .map(p -> new ContactPhoneView(
                        p.getId(),
                        p.getLabel(),
                        maskNumbers ? PhoneNumberUtils.maskPhoneNumber(p.getPhoneOriginal()) : p.getPhoneOriginal(),
                        maskNumbers && p.getPhoneNormalized() != null
                                ? PhoneNumberUtils.maskPhoneNumber(p.getPhoneNormalized())
                                : p.getPhoneNormalized(),
                        p.isPrimary()))
                .toList();

        List<DuplicateCandidateView> duplicateCandidates =
                findDuplicateCandidates(orgId, contact, phoneRows, maskNumbers);

        List<ContactNoteEntity> noteEntities =
                noteRepository.findByOrganizationIdAndContactIdOrderByCreatedAtDesc(orgId, contact.getId());
        List<CallEventEntity> callEntities =
                callEventRepository.findByOrganizationIdAndContactIdOrderByEventTimestampDesc(
                        orgId, contact.getId());
        List<FollowUpEntity> followUpEntities =
                followUpRepository.findByOrganizationIdAndContactIdOrderByDueAtDesc(orgId, contact.getId());
        List<ContactActivityEventEntity> activityEntities =
                activityRepository.findByOrganizationIdAndContactIdOrderByCreatedAtDesc(orgId, contact.getId());
        List<ContactDealsPort.DealSummaryForContact> dealSummaries =
                dealsPort != null ? dealsPort.findDealsForContact(orgId, contact.getId()) : List.of();

        Set<UUID> userIds = new HashSet<>();
        if (contact.getOwnerUserId() != null) userIds.add(contact.getOwnerUserId());
        noteEntities.forEach(n -> userIds.add(n.getAuthorUserId()));
        callEntities.forEach(c -> userIds.add(c.getEmployeeUserId()));
        followUpEntities.forEach(f -> userIds.add(f.getOwnerUserId()));
        activityEntities.stream().map(ContactActivityEventEntity::getActorUserId)
                .filter(Objects::nonNull).forEach(userIds::add);
        Map<UUID, UserEntity> usersById = loadUsersById(userIds);

        List<NoteView> notes = noteEntities.stream()
                .map(n -> {
                    UserEntity author = usersById.get(n.getAuthorUserId());
                    return new NoteView(
                            n.getId(),
                            n.getContactId(),
                            n.getCallEventId(),
                            n.getAuthorUserId(),
                            author != null ? author.getFullName() : "",
                            n.getBody(),
                            n.getCreatedAt());
                })
                .toList();

        List<TimelineItemView> timeline = new ArrayList<>();
        for (CallEventEntity c : callEntities) {
            UserEntity emp = usersById.get(c.getEmployeeUserId());
            String number = maskNumbers ? PhoneNumberUtils.maskPhoneNumber(c.getPhoneOriginal()) : c.getPhoneOriginal();
            timeline.add(new TimelineItemView(
                    c.getId(),
                    "CALL",
                    c.getCallType().name() + " call (" + number + ")",
                    c.getDurationSeconds() != null ? "Duration: " + c.getDurationSeconds() + "s" : "Unconnected",
                    emp != null ? emp.getFullName() : "",
                    c.getEventTimestamp()));
        }
        for (NoteView n : notes) {
            timeline.add(new TimelineItemView(
                    n.id(), "NOTE", "Note added", n.body(), n.authorName(), n.createdAt()));
        }
        for (FollowUpEntity f : followUpEntities) {
            UserEntity fOwner = usersById.get(f.getOwnerUserId());
            timeline.add(new TimelineItemView(
                    f.getId(),
                    "FOLLOW_UP",
                    "Follow-up (" + f.getStatus().name() + "): " + f.getTitle(),
                    "Due: " + f.getDueAt().toString(),
                    fOwner != null ? fOwner.getFullName() : "",
                    f.getCreatedAt()));
        }
        for (ContactActivityEventEntity a : activityEntities) {
            UserEntity actor = a.getActorUserId() != null ? usersById.get(a.getActorUserId()) : null;
            timeline.add(new TimelineItemView(
                    a.getId(),
                    a.getEventType(),
                    a.getSummary(),
                    "",
                    actor != null ? actor.getFullName() : "",
                    a.getCreatedAt()));
        }
        for (ContactDealsPort.DealSummaryForContact d : dealSummaries) {
            timeline.add(new TimelineItemView(
                    d.id(),
                    "OPPORTUNITY",
                    "Deal (" + d.status() + "): " + d.title(),
                    d.currency() + " " + d.amount(),
                    "",
                    d.lastActivityAt()));
        }
        timeline.sort(Comparator.comparing(TimelineItemView::timestamp).reversed());

        UserEntity owner = contact.getOwnerUserId() != null ? usersById.get(contact.getOwnerUserId()) : null;
        return new ContactDetailView(
                contact.getId(),
                contact.getOrganizationId(),
                contact.getOwnerUserId(),
                owner != null ? owner.getFullName() : "",
                contact.getFullName(),
                maskNumbers && contact.getPrimaryPhoneOriginal() != null
                        ? PhoneNumberUtils.maskPhoneNumber(contact.getPrimaryPhoneOriginal())
                        : contact.getPrimaryPhoneOriginal(),
                maskNumbers && contact.getPrimaryPhoneNormalized() != null
                        ? PhoneNumberUtils.maskPhoneNumber(contact.getPrimaryPhoneNormalized())
                        : contact.getPrimaryPhoneNormalized(),
                maskNumbers,
                contact.getEmail(),
                contact.getCompany(),
                contact.getSource(),
                contact.getLeadStatus(),
                readTags(contact.getTagsJson()),
                readCustomFields(contact.getCustomFieldsJson()),
                phoneViews,
                duplicateCandidates,
                notes,
                dealSummaries,
                timeline,
                contact.getCreatedAt(),
                contact.getUpdatedAt());
    }

    private List<DuplicateCandidateView> findDuplicateCandidates(
            UUID orgId,
            ContactEntity target,
            List<ContactPhoneEntity> phoneRows,
            boolean maskNumbers) {
        Set<UUID> candidateIds = new LinkedHashSet<>();

        List<String> norms = phoneRows.stream()
                .map(ContactPhoneEntity::getPhoneNormalized)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!norms.isEmpty()) {
            phoneRepository.findByOrganizationIdAndPhoneNormalizedIn(orgId, norms)
                    .forEach(p -> candidateIds.add(p.getContactId()));
        }
        if (target.getEmail() != null && !target.getEmail().isBlank()) {
            contactRepository
                    .findByOrganizationIdAndMergedIntoContactIdIsNullAndEmailIgnoreCase(
                            orgId, target.getEmail())
                    .forEach(c -> candidateIds.add(c.getId()));
        }
        candidateIds.remove(target.getId());
        if (candidateIds.isEmpty()) {
            return List.of();
        }
        return contactRepository
                .findByOrganizationIdAndMergedIntoContactIdIsNullAndIdIn(orgId, candidateIds)
                .stream()
                .map(c -> new DuplicateCandidateView(
                        c.getId(),
                        c.getFullName(),
                        maskNumbers && c.getPrimaryPhoneOriginal() != null
                                ? PhoneNumberUtils.maskPhoneNumber(c.getPrimaryPhoneOriginal())
                                : c.getPrimaryPhoneOriginal(),
                        c.getEmail(),
                        c.getLeadStatus(),
                        target.getEmail() != null && target.getEmail().equalsIgnoreCase(c.getEmail())
                                ? "EMAIL_MATCH"
                                : "PHONE_MATCH"))
                .toList();
    }

    private void autoLinkMatchingCalls(
            UUID orgId, ContactEntity contact, List<NormalizedPhoneInput> phones) {
        Set<String> normNumbers = phones.stream()
                .map(NormalizedPhoneInput::normalized)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Instant now = Instant.now();
        for (String norm : normNumbers) {
            List<CallEventEntity> unlinked =
                    callEventRepository.findByOrganizationIdAndPhoneNormalizedAndContactIdIsNull(
                            orgId, norm);
            for (CallEventEntity call : unlinked) {
                call.setContactId(contact.getId());
                call.setContactNameSnapshot(contact.getFullName());
                call.setLeadStatus(contact.getLeadStatus());
                call.setUpdatedAt(now);
                callEventRepository.save(call);
            }
        }
    }

    private void syncSnapshotsOnLinkedCalls(UUID orgId, ContactEntity contact, Instant now) {
        List<CallEventEntity> linkedCalls =
                callEventRepository.findByOrganizationIdAndContactId(orgId, contact.getId());
        for (CallEventEntity call : linkedCalls) {
            call.setContactNameSnapshot(contact.getFullName());
            call.setLeadStatus(contact.getLeadStatus());
            call.setUpdatedAt(now);
            callEventRepository.save(call);
        }
    }

    private ContactEntity resolveUnmergedOrSurvivor(UUID orgId, UUID contactId) {
        ContactEntity current = contactRepository
                .findByIdAndOrganizationId(contactId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", "Contact not found"));
        int guard = 0;
        while (current.isMerged() && guard++ < 5) {
            UUID survivorId = current.getMergedIntoContactId();
            current = contactRepository
                    .findByIdAndOrganizationId(survivorId, orgId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", "Merged survivor contact not found"));
        }
        return current;
    }

    private void validateActiveOrgMember(UUID orgId, UUID userId) {
        Optional<MembershipEntity> membership =
                membershipRepository.findByOrganizationIdAndUserId(orgId, userId);
        if (membership.isEmpty() || !membership.get().isActive()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_OWNER",
                    "Target owner must be an active member of this organization");
        }
    }

    private void recordActivity(
            UUID orgId,
            UUID contactId,
            UUID actorUserId,
            String eventType,
            String summary,
            Map<String, Object> details,
            Instant now) {
        activityRepository.save(new ContactActivityEventEntity(
                UUID.randomUUID(),
                orgId,
                contactId,
                actorUserId,
                eventType,
                summary,
                writeJson(details),
                now));
    }

    private List<NormalizedPhoneInput> sanitizeAndNormalizePhones(List<PhoneInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        List<NormalizedPhoneInput> result = new ArrayList<>();
        boolean sawPrimary = false;
        for (PhoneInput input : inputs) {
            if (input == null || input.phoneNumber() == null || input.phoneNumber().isBlank()) {
                continue;
            }
            String orig = trimToNull(input.phoneNumber(), 64);
            if (orig == null) continue;
            String norm = PhoneNumberUtils.normalizeToE164(orig);
            String label = (input.label() == null || input.label().isBlank())
                    ? "MOBILE"
                    : trimToNull(input.label().toUpperCase(Locale.ROOT), 40);
            boolean isPrimary = Boolean.TRUE.equals(input.isPrimary()) && !sawPrimary;
            if (isPrimary) sawPrimary = true;
            result.add(new NormalizedPhoneInput(label, orig, norm, isPrimary));
        }
        if (!result.isEmpty() && !sawPrimary) {
            NormalizedPhoneInput first = result.get(0);
            result.set(0, new NormalizedPhoneInput(first.label(), first.original(), first.normalized(), true));
        }
        return result;
    }

    private void savePhoneRows(
            UUID orgId, UUID contactId, List<NormalizedPhoneInput> phones, Instant now) {
        for (NormalizedPhoneInput p : phones) {
            phoneRepository.save(new ContactPhoneEntity(
                    UUID.randomUUID(),
                    orgId,
                    contactId,
                    p.label(),
                    p.original(),
                    p.normalized(),
                    p.isPrimary(),
                    now));
        }
    }

    private Specification<ContactEntity> buildContactSpec(
            UUID orgId, ScopeContext scope, String search, UUID ownerUserId, String leadStatus) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));
            predicates.add(cb.isNull(root.get("mergedIntoContactId")));

            if (!scope.organizationWide()) {
                predicates.add(root.get("ownerUserId").in(scope.allowedUserIds()));
            }
            if (ownerUserId != null) {
                predicates.add(cb.equal(root.get("ownerUserId"), ownerUserId));
            }
            if (leadStatus != null && !leadStatus.isBlank()) {
                predicates.add(cb.equal(root.get("leadStatus"), LeadStatusService.normalizeCode(leadStatus)));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("fullName")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("primaryPhoneOriginal"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("primaryPhoneNormalized"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("email"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("company"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("tagsJson"), "")), pattern)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private Sort buildSafeSort(String sortBy, String sortDir) {
        String field = (sortBy == null || sortBy.isBlank()) ? "updatedAt" : sortBy.trim();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT_FIELD", "Unsupported sort column");
        }
        Sort.Direction dir = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(dir, field);
    }

    private ContactSummaryView toSummaryView(
            ContactEntity c, UserEntity owner, boolean maskNumbers) {
        return new ContactSummaryView(
                c.getId(),
                c.getOwnerUserId(),
                owner != null ? owner.getFullName() : "",
                c.getFullName(),
                maskNumbers && c.getPrimaryPhoneOriginal() != null
                        ? PhoneNumberUtils.maskPhoneNumber(c.getPrimaryPhoneOriginal())
                        : c.getPrimaryPhoneOriginal(),
                maskNumbers && c.getPrimaryPhoneNormalized() != null
                        ? PhoneNumberUtils.maskPhoneNumber(c.getPrimaryPhoneNormalized())
                        : c.getPrimaryPhoneNormalized(),
                maskNumbers,
                c.getEmail(),
                c.getCompany(),
                c.getSource(),
                c.getLeadStatus(),
                readTags(c.getTagsJson()),
                readCustomFields(c.getCustomFieldsJson()),
                c.getCreatedAt(),
                c.getUpdatedAt());
    }

    private Map<UUID, UserEntity> loadUsersById(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));
    }

    private List<String> sanitizeTags(List<String> tags) {
        if (tags == null) return List.of();
        return tags.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(t -> !t.isEmpty())
                .distinct()
                .limit(20)
                .toList();
    }

    private Map<String, String> sanitizeCustomFields(Map<String, String> fields) {
        if (fields == null) return Map.of();
        Map<String, String> out = new LinkedHashMap<>();
        fields.forEach((k, v) -> {
            if (k != null && !k.isBlank() && v != null) {
                out.put(k.trim(), v.trim());
            }
        });
        return out;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return value instanceof List<?> ? "[]" : "{}";
        }
    }

    private List<String> readTags(String json) {
        try {
            return objectMapper.readValue(json, STRING_LIST_TYPE);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private Map<String, String> readCustomFields(String json) {
        try {
            return objectMapper.readValue(json, STRING_MAP_TYPE);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private static String trimToNull(String value, int maxLen) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private record NormalizedPhoneInput(
            String label, String original, String normalized, boolean isPrimary) {}

    public record PhoneInput(String label, String phoneNumber, Boolean isPrimary) {}

    public record CreateContactCommand(
            String fullName,
            List<PhoneInput> phones,
            String email,
            String company,
            String source,
            String leadStatus,
            UUID ownerUserId,
            List<String> tags,
            Map<String, String> customFields,
            UUID linkCallEventId) {}

    public record UpdateContactCommand(
            String fullName,
            List<PhoneInput> phones,
            String email,
            String company,
            String source,
            String leadStatus,
            UUID ownerUserId,
            List<String> tags,
            Map<String, String> customFields) {}

    public record AddNoteCommand(UUID contactId, UUID callEventId, String body) {}

    public record ContactPhoneView(
            UUID id, String label, String phoneNumber, String phoneNormalized, boolean isPrimary) {}

    public record DuplicateCandidateView(
            UUID id,
            String fullName,
            String primaryPhone,
            String email,
            String leadStatus,
            String matchReason) {}

    public record NoteView(
            UUID id,
            UUID contactId,
            UUID callEventId,
            UUID authorUserId,
            String authorName,
            String body,
            Instant createdAt) {}

    public record TimelineItemView(
            UUID id,
            String type,
            String title,
            String detail,
            String actorName,
            Instant timestamp) {}

    public record ContactSummaryView(
            UUID id,
            UUID ownerUserId,
            String ownerName,
            String fullName,
            String primaryPhone,
            String primaryPhoneNormalized,
            boolean phoneMasked,
            String email,
            String company,
            String source,
            String leadStatus,
            List<String> tags,
            Map<String, String> customFields,
            Instant createdAt,
            Instant updatedAt) {}

    public record ContactsPageResponse(
            List<ContactSummaryView> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean phoneMaskingApplied) {}

    public record ContactDetailView(
            UUID id,
            UUID organizationId,
            UUID ownerUserId,
            String ownerName,
            String fullName,
            String primaryPhone,
            String primaryPhoneNormalized,
            boolean phoneMasked,
            String email,
            String company,
            String source,
            String leadStatus,
            List<String> tags,
            Map<String, String> customFields,
            List<ContactPhoneView> phones,
            List<DuplicateCandidateView> duplicateCandidates,
            List<NoteView> notes,
            List<ContactDealsPort.DealSummaryForContact> deals,
            List<TimelineItemView> timeline,
            Instant createdAt,
            Instant updatedAt) {}
}
