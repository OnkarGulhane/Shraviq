package com.callos.platform.crm;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.events.PlatformBusinessEvent;
import com.callos.platform.events.PlatformEventPublisher;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TenantAccessService.ScopeContext;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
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
 * Manages scheduled Follow-ups stored strictly in UTC and rendered in org timezone on clients (CRM-009, CRM-010).
 */
@Service
public class FollowUpService {

    private final FollowUpRepository followUpRepository;
    private final ContactRepository contactRepository;
    private final CallEventRepository callEventRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final TenantAccessService tenantAccessService;
    private final AuditService auditService;
    private final PlatformEventPublisher eventPublisher;

    public FollowUpService(
            FollowUpRepository followUpRepository,
            ContactRepository contactRepository,
            CallEventRepository callEventRepository,
            MembershipRepository membershipRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            AuditService auditService) {
        this(
                followUpRepository,
                contactRepository,
                callEventRepository,
                membershipRepository,
                userRepository,
                tenantAccessService,
                auditService,
                PlatformEventPublisher.noop());
    }

    @Autowired
    public FollowUpService(
            FollowUpRepository followUpRepository,
            ContactRepository contactRepository,
            CallEventRepository callEventRepository,
            MembershipRepository membershipRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            AuditService auditService,
            PlatformEventPublisher eventPublisher) {
        this.followUpRepository = followUpRepository;
        this.contactRepository = contactRepository;
        this.callEventRepository = callEventRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.tenantAccessService = tenantAccessService;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher != null ? eventPublisher : PlatformEventPublisher.noop();
    }

    @Transactional(readOnly = true)
    public FollowUpsPageResponse listFollowUps(
            AuthenticatedPrincipal principal,
            FollowUpFilter filter,
            int page,
            int size) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.FOLLOWUPS_MANAGE, filter.ownerUserId());
        UUID orgId = principal.activeOrganizationId();

        int boundedPage = Math.max(0, page);
        int boundedSize = Math.min(Math.max(1, size), 100);
        Sort sort = Sort.by(Sort.Direction.ASC, "dueAt");

        Instant now = Instant.now();
        Specification<FollowUpEntity> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));
            if (!scope.organizationWide()) {
                predicates.add(root.get("ownerUserId").in(scope.allowedUserIds()));
            }
            if (filter.ownerUserId() != null) {
                predicates.add(cb.equal(root.get("ownerUserId"), filter.ownerUserId()));
            }
            if (filter.contactId() != null) {
                predicates.add(cb.equal(root.get("contactId"), filter.contactId()));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            if (Boolean.TRUE.equals(filter.overdueOnly())) {
                predicates.add(cb.equal(root.get("status"), FollowUpStatus.PENDING));
                predicates.add(cb.lessThan(root.get("dueAt"), now));
            }
            if (filter.dueFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("dueAt"), filter.dueFrom()));
            }
            if (filter.dueTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("dueAt"), filter.dueTo()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<FollowUpEntity> result =
                followUpRepository.findAll(spec, PageRequest.of(boundedPage, boundedSize, sort));
        List<FollowUpEntity> rows = result.getContent();

        Set<UUID> userIds = new HashSet<>();
        Set<UUID> contactIds = new HashSet<>();
        for (FollowUpEntity f : rows) {
            userIds.add(f.getOwnerUserId());
            if (f.getContactId() != null) contactIds.add(f.getContactId());
        }
        Map<UUID, UserEntity> usersById = loadUsersById(userIds);
        Map<UUID, ContactEntity> contactsById = contactIds.isEmpty()
                ? Map.of()
                : contactRepository.findAllById(contactIds).stream()
                        .collect(Collectors.toMap(ContactEntity::getId, c -> c));

        List<FollowUpView> items = rows.stream()
                .map(f -> toView(
                        f,
                        usersById.get(f.getOwnerUserId()),
                        f.getContactId() != null ? contactsById.get(f.getContactId()) : null,
                        now))
                .toList();

        return new FollowUpsPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional
    public FollowUpView createFollowUp(
            AuthenticatedPrincipal principal, CreateFollowUpCommand cmd, String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.FOLLOWUPS_MANAGE, cmd.ownerUserId());
        UUID orgId = principal.activeOrganizationId();
        UUID ownerUserId = cmd.ownerUserId() != null ? cmd.ownerUserId() : principal.userId();
        validateActiveOrgMember(orgId, ownerUserId);
        tenantAccessService.enforceOwnerAccess(scope, ownerUserId, "follow-up owner");

        UUID resolvedContactId = cmd.contactId();
        if (cmd.callEventId() != null) {
            CallEventEntity call = callEventRepository
                    .findByIdAndOrganizationId(cmd.callEventId(), orgId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Call record not found"));
            if (resolvedContactId == null && call.getContactId() != null) {
                resolvedContactId = call.getContactId();
            }
        }

        ContactEntity contact = null;
        if (resolvedContactId != null) {
            contact = contactRepository
                    .findByIdAndOrganizationId(resolvedContactId, orgId)
                    .filter(c -> !c.isMerged())
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", "Contact not found"));
        }

        Instant now = Instant.now();
        FollowUpEntity entity = new FollowUpEntity(
                UUID.randomUUID(),
                orgId,
                resolvedContactId,
                cmd.callEventId(),
                ownerUserId,
                cmd.title().trim(),
                trimToNull(cmd.notes(), 1000),
                cmd.dueAt(),
                FollowUpStatus.PENDING,
                principal.userId(),
                now,
                now);
        followUpRepository.save(entity);

        refreshNextFollowUpOnCall(orgId, cmd.callEventId(), now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "FOLLOW_UP_CREATED",
                "FollowUp",
                entity.getId().toString(),
                Map.of("dueAt", cmd.dueAt().toString(), "ownerUserId", ownerUserId.toString()),
                ipAddress);

        eventPublisher.publish(new PlatformBusinessEvent(
                orgId,
                "followup.created",
                "FollowUp",
                entity.getId(),
                principal.userId(),
                Map.of(
                        "followUpId", entity.getId().toString(),
                        "ownerUserId", ownerUserId.toString(),
                        "title", entity.getTitle(),
                        "dueAt", entity.getDueAt().toString(),
                        "contactId", resolvedContactId != null ? resolvedContactId.toString() : "",
                        "callEventId", cmd.callEventId() != null ? cmd.callEventId().toString() : ""),
                now));

        UserEntity owner = userRepository.findById(ownerUserId).orElse(null);
        return toView(entity, owner, contact, now);
    }

    @Transactional
    public FollowUpView updateFollowUp(
            AuthenticatedPrincipal principal,
            UUID followUpId,
            UpdateFollowUpCommand cmd,
            String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.FOLLOWUPS_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();

        FollowUpEntity entity = followUpRepository
                .findByIdAndOrganizationId(followUpId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "FOLLOW_UP_NOT_FOUND", "Follow-up not found"));
        tenantAccessService.enforceOwnerAccess(scope, entity.getOwnerUserId(), "follow-up");

        Instant now = Instant.now();
        if (cmd.title() != null && !cmd.title().isBlank()) {
            entity.setTitle(cmd.title().trim());
        }
        if (cmd.notes() != null) {
            entity.setNotes(trimToNull(cmd.notes(), 1000));
        }
        if (cmd.dueAt() != null) {
            entity.setDueAt(cmd.dueAt());
        }
        if (cmd.ownerUserId() != null && !cmd.ownerUserId().equals(entity.getOwnerUserId())) {
            validateActiveOrgMember(orgId, cmd.ownerUserId());
            tenantAccessService.enforceOwnerAccess(scope, cmd.ownerUserId(), "target follow-up owner");
            entity.setOwnerUserId(cmd.ownerUserId());
        }
        if (cmd.status() != null && cmd.status() != entity.getStatus()) {
            entity.setStatus(cmd.status());
            if (cmd.status() == FollowUpStatus.COMPLETED) {
                entity.setCompletedAt(now);
                entity.setCompletedByUserId(principal.userId());
            } else {
                entity.setCompletedAt(null);
                entity.setCompletedByUserId(null);
            }
        }
        entity.setUpdatedAt(now);
        followUpRepository.save(entity);

        refreshNextFollowUpOnCall(orgId, entity.getCallEventId(), now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "FOLLOW_UP_UPDATED",
                "FollowUp",
                entity.getId().toString(),
                Map.of("status", entity.getStatus().name()),
                ipAddress);

        UserEntity owner = userRepository.findById(entity.getOwnerUserId()).orElse(null);
        ContactEntity contact = entity.getContactId() != null
                ? contactRepository.findByIdAndOrganizationId(entity.getContactId(), orgId).orElse(null)
                : null;
        return toView(entity, owner, contact, now);
    }

    private void refreshNextFollowUpOnCall(UUID orgId, UUID callEventId, Instant now) {
        if (callEventId == null) {
            return;
        }
        Optional<CallEventEntity> maybeCall =
                callEventRepository.findByIdAndOrganizationId(callEventId, orgId);
        if (maybeCall.isEmpty()) {
            return;
        }
        Instant nextPendingDue = followUpRepository
                .findFirstByOrganizationIdAndCallEventIdAndStatusOrderByDueAtAsc(
                        orgId, callEventId, FollowUpStatus.PENDING)
                .map(FollowUpEntity::getDueAt)
                .orElse(null);
        CallEventEntity call = maybeCall.get();
        call.setNextFollowUpAt(nextPendingDue);
        call.setUpdatedAt(now);
        callEventRepository.save(call);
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

    private Map<UUID, UserEntity> loadUsersById(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));
    }

    private FollowUpView toView(
            FollowUpEntity f, UserEntity owner, ContactEntity contact, Instant now) {
        boolean overdue = f.getStatus() == FollowUpStatus.PENDING && f.getDueAt().isBefore(now);
        return new FollowUpView(
                f.getId(),
                f.getContactId(),
                contact != null ? contact.getFullName() : null,
                f.getCallEventId(),
                f.getOwnerUserId(),
                owner != null ? owner.getFullName() : "",
                f.getTitle(),
                f.getNotes(),
                f.getDueAt(),
                f.getStatus(),
                overdue,
                f.getCompletedAt(),
                f.getCreatedAt());
    }

    private static String trimToNull(String value, int maxLen) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    public record FollowUpFilter(
            FollowUpStatus status,
            UUID ownerUserId,
            UUID contactId,
            Instant dueFrom,
            Instant dueTo,
            Boolean overdueOnly) {}

    public record CreateFollowUpCommand(
            UUID contactId,
            UUID callEventId,
            UUID ownerUserId,
            String title,
            String notes,
            Instant dueAt) {}

    public record UpdateFollowUpCommand(
            String title,
            String notes,
            Instant dueAt,
            UUID ownerUserId,
            FollowUpStatus status) {}

    public record FollowUpView(
            UUID id,
            UUID contactId,
            String contactName,
            UUID callEventId,
            UUID ownerUserId,
            String ownerName,
            String title,
            String notes,
            Instant dueAt,
            FollowUpStatus status,
            boolean overdue,
            Instant completedAt,
            Instant createdAt) {}

    public record FollowUpsPageResponse(
            List<FollowUpView> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}
}
