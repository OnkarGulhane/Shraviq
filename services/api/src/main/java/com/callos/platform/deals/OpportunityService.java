package com.callos.platform.deals;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.calls.PhoneNumberUtils;
import com.callos.platform.crm.ContactEntity;
import com.callos.platform.crm.ContactRepository;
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
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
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
 * Manages sales Opportunities / Deals, outcome closures, reopening with preserved history,
 * RBAC scope enforcement, and single-source-of-truth pipeline metrics (DEAL-001..011).
 */
@Service
public class OpportunityService {

    private static final Pattern ISO_CURRENCY_PATTERN = Pattern.compile("^[A-Z]{3}$");
    private static final Set<String> ALLOWED_DATE_BASES =
            Set.of("createdAt", "lastActivityAt", "actualCloseAt");
    private static final Set<String> ALLOWED_SORT_FIELDS =
            Set.of("lastActivityAt", "createdAt", "amount", "status", "expectedCloseDate");

    private final OpportunityRepository opportunityRepository;
    private final OpportunityStatusHistoryRepository historyRepository;
    private final ContactRepository contactRepository;
    private final CallEventRepository callEventRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final TenantAccessService tenantAccessService;
    private final AuditService auditService;
    private final PlatformEventPublisher eventPublisher;

    public OpportunityService(
            OpportunityRepository opportunityRepository,
            OpportunityStatusHistoryRepository historyRepository,
            ContactRepository contactRepository,
            CallEventRepository callEventRepository,
            MembershipRepository membershipRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            AuditService auditService) {
        this(
                opportunityRepository,
                historyRepository,
                contactRepository,
                callEventRepository,
                membershipRepository,
                userRepository,
                tenantAccessService,
                auditService,
                PlatformEventPublisher.noop());
    }

    @Autowired
    public OpportunityService(
            OpportunityRepository opportunityRepository,
            OpportunityStatusHistoryRepository historyRepository,
            ContactRepository contactRepository,
            CallEventRepository callEventRepository,
            MembershipRepository membershipRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            AuditService auditService,
            PlatformEventPublisher eventPublisher) {
        this.opportunityRepository = opportunityRepository;
        this.historyRepository = historyRepository;
        this.contactRepository = contactRepository;
        this.callEventRepository = callEventRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.tenantAccessService = tenantAccessService;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher != null ? eventPublisher : PlatformEventPublisher.noop();
    }

    @Transactional
    public OpportunityDetailView createOpportunity(
            AuthenticatedPrincipal principal, CreateOpportunityCommand cmd, String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.OPPORTUNITIES_MANAGE, cmd.ownerUserId());
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        ContactEntity contact = contactRepository
                .findByIdAndOrganizationId(cmd.contactId(), orgId)
                .filter(c -> !c.isMerged())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CONTACT_NOT_FOUND", "Contact not found"));
        tenantAccessService.enforceOwnerAccess(scope, contact.getOwnerUserId(), "contact");

        UUID ownerUserId = cmd.ownerUserId() != null ? cmd.ownerUserId() : principal.userId();
        validateActiveOrgMember(orgId, ownerUserId);
        tenantAccessService.enforceOwnerAccess(scope, ownerUserId, "opportunity owner");

        BigDecimal normalizedAmount = normalizeAmount(cmd.amount());
        String normalizedCurrency = normalizeCurrency(cmd.currency(), org.getCurrency());

        Instant now = Instant.now();
        UUID opportunityId = UUID.randomUUID();
        OpportunityEntity entity = new OpportunityEntity(
                opportunityId,
                orgId,
                contact.getId(),
                ownerUserId,
                cmd.title().trim(),
                OpportunityStatus.OPEN,
                normalizedAmount,
                normalizedCurrency,
                cmd.expectedCloseDate(),
                trimToNull(cmd.notes(), 2000),
                now,
                now,
                now);
        opportunityRepository.save(entity);

        historyRepository.save(new OpportunityStatusHistoryEntity(
                UUID.randomUUID(),
                orgId,
                opportunityId,
                null,
                OpportunityStatus.OPEN.name(),
                "Opportunity created",
                principal.userId(),
                now));

        syncCallDealStatus(orgId, contact.getId(), OpportunityStatus.OPEN.name(), now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "OPPORTUNITY_CREATED",
                "Opportunity",
                opportunityId.toString(),
                Map.of(
                        "title", entity.getTitle(),
                        "amount", normalizedAmount.toPlainString(),
                        "currency", normalizedCurrency),
                ipAddress);

        eventPublisher.publish(new PlatformBusinessEvent(
                orgId,
                "opportunity.status_changed",
                "Opportunity",
                opportunityId,
                principal.userId(),
                Map.of(
                        "opportunityId", opportunityId.toString(),
                        "contactId", contact.getId().toString(),
                        "title", entity.getTitle(),
                        "previousStatus", "",
                        "newStatus", OpportunityStatus.OPEN.name(),
                        "amount", normalizedAmount.toPlainString(),
                        "currency", normalizedCurrency),
                now));

        return buildDetailView(org, principal, entity);
    }

    @Transactional(readOnly = true)
    public OpportunitiesPageResponse listOpportunities(
            AuthenticatedPrincipal principal,
            OpportunityFilter filter,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.OPPORTUNITIES_MANAGE, filter.ownerUserId());
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);
        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);

        String dateBasis = resolveDateBasis(filter.dateBasis());
        Sort sort = buildSafeSort(sortBy, sortDir);
        int boundedPage = Math.max(0, page);
        int boundedSize = Math.min(Math.max(1, size), 100);

        Set<UUID> searchContactIds = resolveSearchContactIds(orgId, filter.search());
        Specification<OpportunityEntity> spec =
                buildSpec(orgId, scope, filter, dateBasis, searchContactIds);

        // Compute aggregate summary across the exact filtered scope so metrics and table stay consistent (UI-003).
        List<OpportunityEntity> allMatching = opportunityRepository.findAll(spec);
        OpportunitySummaryMetrics summary = computeMetrics(allMatching, org.getCurrency());

        Page<OpportunityEntity> pageResult =
                opportunityRepository.findAll(spec, PageRequest.of(boundedPage, boundedSize, sort));
        List<OpportunityEntity> rows = pageResult.getContent();

        Set<UUID> ownerIds = rows.stream().map(OpportunityEntity::getOwnerUserId).collect(Collectors.toSet());
        Set<UUID> contactIds = rows.stream().map(OpportunityEntity::getContactId).collect(Collectors.toSet());

        Map<UUID, UserEntity> owners = loadUsersById(ownerIds);
        Map<UUID, ContactEntity> contacts = contactIds.isEmpty()
                ? Map.of()
                : contactRepository.findAllById(contactIds).stream()
                        .collect(Collectors.toMap(ContactEntity::getId, c -> c));
        Map<UUID, ContactCallStats> callStatsByContact = computeContactCallStats(orgId, contactIds);

        List<OpportunityListItem> items = rows.stream()
                .map(o -> {
                    ContactEntity contact = contacts.get(o.getContactId());
                    UserEntity owner = owners.get(o.getOwnerUserId());
                    ContactCallStats stats =
                            callStatsByContact.getOrDefault(o.getContactId(), ContactCallStats.EMPTY);
                    String contactPhone = contact != null && contact.getPrimaryPhoneOriginal() != null
                            ? (maskNumbers
                                    ? PhoneNumberUtils.maskPhoneNumber(contact.getPrimaryPhoneOriginal())
                                    : contact.getPrimaryPhoneOriginal())
                            : null;
                    return new OpportunityListItem(
                            o.getId(),
                            o.getContactId(),
                            contact != null ? contact.getFullName() : "",
                            contactPhone,
                            maskNumbers,
                            o.getOwnerUserId(),
                            owner != null ? owner.getFullName() : "",
                            o.getTitle(),
                            o.getStatus(),
                            o.getAmount(),
                            o.getCurrency(),
                            o.getExpectedCloseDate(),
                            o.getActualCloseAt(),
                            o.getCloseReason(),
                            o.getCloseCount(),
                            stats.totalCalls(),
                            stats.totalDurationSeconds(),
                            stats.lastCallAt(),
                            o.getLastActivityAt(),
                            o.getCreatedAt());
                })
                .toList();

        return new OpportunitiesPageResponse(
                items,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages(),
                dateBasis,
                maskNumbers,
                summary);
    }

    @Transactional(readOnly = true)
    public OpportunityDetailView getOpportunityDetail(
            AuthenticatedPrincipal principal, UUID opportunityId) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.OPPORTUNITIES_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        OpportunityEntity entity = opportunityRepository
                .findByIdAndOrganizationId(opportunityId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "OPPORTUNITY_NOT_FOUND", "Opportunity not found"));
        tenantAccessService.enforceOwnerAccess(scope, entity.getOwnerUserId(), "opportunity");

        return buildDetailView(org, principal, entity);
    }

    @Transactional
    public OpportunityDetailView closeOpportunity(
            AuthenticatedPrincipal principal,
            UUID opportunityId,
            CloseOpportunityCommand cmd,
            String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.OPPORTUNITIES_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        OpportunityEntity entity = opportunityRepository
                .findByIdAndOrganizationId(opportunityId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "OPPORTUNITY_NOT_FOUND", "Opportunity not found"));
        tenantAccessService.enforceOwnerAccess(scope, entity.getOwnerUserId(), "opportunity");

        if (cmd.outcome() == null || !cmd.outcome().isClosed()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CLOSE_OUTCOME",
                    "Closing an opportunity requires outcome CLOSED_WON or CLOSED_LOST");
        }
        if (entity.getStatus().isClosed()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "ALREADY_CLOSED",
                    "Opportunity is already closed; reopen it before closing again");
        }
        if (cmd.closeReason() == null || cmd.closeReason().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "MISSING_CLOSE_REASON",
                    "Closing reason is required (DEAL-009)");
        }

        Instant now = Instant.now();
        Instant closedAt = cmd.actualCloseAt() != null ? cmd.actualCloseAt() : now;
        OpportunityStatus previousStatus = entity.getStatus();
        String reason = cmd.closeReason().trim();

        entity.setStatus(cmd.outcome());
        entity.setCloseReason(reason.length() <= 500 ? reason : reason.substring(0, 500));
        entity.setActualCloseAt(closedAt);
        entity.setCloseCount(entity.getCloseCount() + 1);
        if (cmd.amount() != null) {
            entity.setAmount(normalizeAmount(cmd.amount()));
        }
        entity.setLastActivityAt(now);
        entity.setUpdatedAt(now);
        opportunityRepository.save(entity);

        historyRepository.save(new OpportunityStatusHistoryEntity(
                UUID.randomUUID(),
                orgId,
                entity.getId(),
                previousStatus.name(),
                cmd.outcome().name(),
                entity.getCloseReason(),
                principal.userId(),
                now));

        syncCallDealStatus(orgId, entity.getContactId(), cmd.outcome().name(), now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "OPPORTUNITY_CLOSED",
                "Opportunity",
                entity.getId().toString(),
                Map.of(
                        "from", previousStatus.name(),
                        "to", cmd.outcome().name(),
                        "reason", entity.getCloseReason(),
                        "closeCount", entity.getCloseCount()),
                ipAddress);

        eventPublisher.publish(new PlatformBusinessEvent(
                orgId,
                "opportunity.status_changed",
                "Opportunity",
                entity.getId(),
                principal.userId(),
                Map.of(
                        "opportunityId", entity.getId().toString(),
                        "contactId", entity.getContactId().toString(),
                        "title", entity.getTitle(),
                        "previousStatus", previousStatus.name(),
                        "newStatus", cmd.outcome().name(),
                        "amount", entity.getAmount().toPlainString(),
                        "currency", entity.getCurrency()),
                now));

        return buildDetailView(org, principal, entity);
    }

    @Transactional
    public OpportunityDetailView reopenOpportunity(
            AuthenticatedPrincipal principal,
            UUID opportunityId,
            ReopenOpportunityCommand cmd,
            String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.OPPORTUNITIES_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        OpportunityEntity entity = opportunityRepository
                .findByIdAndOrganizationId(opportunityId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "OPPORTUNITY_NOT_FOUND", "Opportunity not found"));
        tenantAccessService.enforceOwnerAccess(scope, entity.getOwnerUserId(), "opportunity");

        if (!entity.getStatus().isClosed()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "NOT_CLOSED",
                    "Only closed opportunities can be reopened");
        }
        if (cmd.reason() == null || cmd.reason().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "MISSING_REOPEN_REASON",
                    "Reason is required when reopening an opportunity");
        }

        Instant now = Instant.now();
        OpportunityStatus previousStatus = entity.getStatus();
        String reason = cmd.reason().trim();

        // Retain prior closeCount and actualCloseAt; append REOPENED state in history (DEAL-010).
        entity.setStatus(OpportunityStatus.REOPENED);
        entity.setLastActivityAt(now);
        entity.setUpdatedAt(now);
        opportunityRepository.save(entity);

        historyRepository.save(new OpportunityStatusHistoryEntity(
                UUID.randomUUID(),
                orgId,
                entity.getId(),
                previousStatus.name(),
                OpportunityStatus.REOPENED.name(),
                reason.length() <= 500 ? reason : reason.substring(0, 500),
                principal.userId(),
                now));

        syncCallDealStatus(orgId, entity.getContactId(), OpportunityStatus.REOPENED.name(), now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "OPPORTUNITY_REOPENED",
                "Opportunity",
                entity.getId().toString(),
                Map.of("from", previousStatus.name(), "to", OpportunityStatus.REOPENED.name(), "reason", reason),
                ipAddress);

        eventPublisher.publish(new PlatformBusinessEvent(
                orgId,
                "opportunity.status_changed",
                "Opportunity",
                entity.getId(),
                principal.userId(),
                Map.of(
                        "opportunityId", entity.getId().toString(),
                        "contactId", entity.getContactId().toString(),
                        "title", entity.getTitle(),
                        "previousStatus", previousStatus.name(),
                        "newStatus", OpportunityStatus.REOPENED.name(),
                        "reason", reason),
                now));

        return buildDetailView(org, principal, entity);
    }

    private OpportunityDetailView buildDetailView(
            OrganizationEntity org, AuthenticatedPrincipal principal, OpportunityEntity entity) {
        UUID orgId = org.getId();
        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);
        ContactEntity contact = contactRepository
                .findByIdAndOrganizationId(entity.getContactId(), orgId)
                .orElse(null);

        List<OpportunityStatusHistoryEntity> historyEntities =
                historyRepository.findByOrganizationIdAndOpportunityIdOrderByChangedAtDesc(
                        orgId, entity.getId());
        Set<UUID> userIds = new HashSet<>();
        userIds.add(entity.getOwnerUserId());
        historyEntities.forEach(h -> userIds.add(h.getChangedByUserId()));
        Map<UUID, UserEntity> users = loadUsersById(userIds);

        List<StatusHistoryView> historyViews = historyEntities.stream()
                .map(h -> {
                    UserEntity actor = users.get(h.getChangedByUserId());
                    return new StatusHistoryView(
                            h.getId(),
                            h.getPreviousStatus(),
                            h.getNewStatus(),
                            h.getReason(),
                            h.getChangedByUserId(),
                            actor != null ? actor.getFullName() : "",
                            h.getChangedAt());
                })
                .toList();

        UserEntity owner = users.get(entity.getOwnerUserId());
        String contactPhone = contact != null && contact.getPrimaryPhoneOriginal() != null
                ? (maskNumbers
                        ? PhoneNumberUtils.maskPhoneNumber(contact.getPrimaryPhoneOriginal())
                        : contact.getPrimaryPhoneOriginal())
                : null;

        return new OpportunityDetailView(
                entity.getId(),
                entity.getContactId(),
                contact != null ? contact.getFullName() : "",
                contactPhone,
                maskNumbers,
                entity.getOwnerUserId(),
                owner != null ? owner.getFullName() : "",
                entity.getTitle(),
                entity.getStatus(),
                entity.getAmount(),
                entity.getCurrency(),
                entity.getExpectedCloseDate(),
                entity.getActualCloseAt(),
                entity.getCloseReason(),
                entity.getNotes(),
                entity.getCloseCount(),
                entity.getLastActivityAt(),
                entity.getCreatedAt(),
                historyViews);
    }

    private OpportunitySummaryMetrics computeMetrics(
            List<OpportunityEntity> deals, String defaultCurrency) {
        Set<UUID> clients = new HashSet<>();
        long open = 0;
        long won = 0;
        long lost = 0;
        long reopened = 0;
        BigDecimal totalValue = BigDecimal.ZERO;
        BigDecimal wonValue = BigDecimal.ZERO;

        for (OpportunityEntity d : deals) {
            clients.add(d.getContactId());
            totalValue = totalValue.add(d.getAmount());
            switch (d.getStatus()) {
                case OPEN -> open++;
                case CLOSED_WON -> {
                    won++;
                    wonValue = wonValue.add(d.getAmount());
                }
                case CLOSED_LOST -> lost++;
                case REOPENED -> reopened++;
            }
        }
        long closed = won + lost;
        long total = deals.size();
        // TBD-007 approved formula: CLOSED_WON / (CLOSED_WON + CLOSED_LOST)
        double conversionRate = closed > 0
                ? BigDecimal.valueOf(won * 100.0 / closed)
                        .setScale(1, RoundingMode.HALF_UP)
                        .doubleValue()
                : 0.0;

        return new OpportunitySummaryMetrics(
                clients.size(),
                total,
                open,
                won,
                lost,
                closed,
                reopened,
                conversionRate,
                totalValue.setScale(2, RoundingMode.HALF_UP),
                wonValue.setScale(2, RoundingMode.HALF_UP),
                defaultCurrency);
    }

    private Map<UUID, ContactCallStats> computeContactCallStats(UUID orgId, Set<UUID> contactIds) {
        if (contactIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ContactCallStats> out = new HashMap<>();
        for (UUID cid : contactIds) {
            List<CallEventEntity> calls = callEventRepository.findByOrganizationIdAndContactId(orgId, cid);
            long totalCalls = calls.size();
            long totalDuration = calls.stream()
                    .mapToLong(c -> c.getDurationSeconds() != null ? c.getDurationSeconds() : 0L)
                    .sum();
            Instant lastCall = calls.stream()
                    .map(CallEventEntity::getEventTimestamp)
                    .max(Instant::compareTo)
                    .orElse(null);
            out.put(cid, new ContactCallStats(totalCalls, totalDuration, lastCall));
        }
        return out;
    }

    private Set<UUID> resolveSearchContactIds(UUID orgId, String search) {
        if (search == null || search.isBlank()) {
            return null;
        }
        String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
        Specification<ContactEntity> contactSpec = (root, query, cb) -> cb.and(
                cb.equal(root.get("organizationId"), orgId),
                cb.isNull(root.get("mergedIntoContactId")),
                cb.or(
                        cb.like(cb.lower(root.get("fullName")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("primaryPhoneOriginal"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("primaryPhoneNormalized"), "")), pattern)));
        return contactRepository.findAll(contactSpec).stream()
                .map(ContactEntity::getId)
                .collect(Collectors.toSet());
    }

    private Specification<OpportunityEntity> buildSpec(
            UUID orgId,
            ScopeContext scope,
            OpportunityFilter filter,
            String dateBasis,
            Set<UUID> searchContactIds) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));
            if (!scope.organizationWide()) {
                predicates.add(root.get("ownerUserId").in(scope.allowedUserIds()));
            }
            if (filter.ownerUserId() != null) {
                predicates.add(cb.equal(root.get("ownerUserId"), filter.ownerUserId()));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            if (filter.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get(dateBasis), filter.from()));
            }
            if (filter.to() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get(dateBasis), filter.to()));
            }
            if (filter.search() != null && !filter.search().isBlank()) {
                String pattern = "%" + filter.search().trim().toLowerCase(Locale.ROOT) + "%";
                Predicate titleLike = cb.like(cb.lower(root.get("title")), pattern);
                if (searchContactIds != null && !searchContactIds.isEmpty()) {
                    predicates.add(cb.or(titleLike, root.get("contactId").in(searchContactIds)));
                } else {
                    predicates.add(titleLike);
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private void syncCallDealStatus(
            UUID orgId, UUID contactId, String dealStatus, Instant now) {
        for (CallEventEntity call : callEventRepository.findByOrganizationIdAndContactId(orgId, contactId)) {
            call.setDealStatus(dealStatus);
            call.setUpdatedAt(now);
            callEventRepository.save(call);
        }
    }

    private String resolveDateBasis(String requested) {
        if (requested == null || requested.isBlank()) {
            return "lastActivityAt";
        }
        String clean = requested.trim();
        if (!ALLOWED_DATE_BASES.contains(clean)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DATE_BASIS",
                    "Supported dateBasis values: createdAt, lastActivityAt, actualCloseAt");
        }
        return clean;
    }

    private Sort buildSafeSort(String sortBy, String sortDir) {
        String field = (sortBy == null || sortBy.isBlank()) ? "lastActivityAt" : sortBy.trim();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_SORT_FIELD", "Unsupported sort column");
        }
        Sort.Direction dir = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(dir, field);
    }

    static BigDecimal normalizeAmount(BigDecimal raw) {
        if (raw == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (raw.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AMOUNT",
                    "Opportunity monetary value cannot be negative");
        }
        return raw.setScale(2, RoundingMode.HALF_UP);
    }

    static String normalizeCurrency(String rawCurrency, String fallbackCurrency) {
        String candidate = (rawCurrency == null || rawCurrency.isBlank())
                ? fallbackCurrency
                : rawCurrency.trim().toUpperCase(Locale.ROOT);
        if (!ISO_CURRENCY_PATTERN.matcher(candidate).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENCY",
                    "Currency must be a valid 3-letter ISO code");
        }
        return candidate;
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

    private static String trimToNull(String value, int maxLen) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private record ContactCallStats(long totalCalls, long totalDurationSeconds, Instant lastCallAt) {
        static final ContactCallStats EMPTY = new ContactCallStats(0, 0, null);
    }

    public record OpportunityFilter(
            UUID ownerUserId,
            OpportunityStatus status,
            Instant from,
            Instant to,
            String dateBasis,
            String search) {}

    public record CreateOpportunityCommand(
            UUID contactId,
            UUID ownerUserId,
            String title,
            BigDecimal amount,
            String currency,
            LocalDate expectedCloseDate,
            String notes) {}

    public record CloseOpportunityCommand(
            OpportunityStatus outcome,
            String closeReason,
            Instant actualCloseAt,
            BigDecimal amount) {}

    public record ReopenOpportunityCommand(String reason) {}

    public record StatusHistoryView(
            UUID id,
            String previousStatus,
            String newStatus,
            String reason,
            UUID changedByUserId,
            String changedByName,
            Instant changedAt) {}

    public record OpportunityListItem(
            UUID id,
            UUID contactId,
            String contactName,
            String contactPhone,
            boolean phoneMasked,
            UUID ownerUserId,
            String ownerName,
            String title,
            OpportunityStatus status,
            BigDecimal amount,
            String currency,
            LocalDate expectedCloseDate,
            Instant actualCloseAt,
            String closeReason,
            int closeCount,
            long totalCalls,
            long totalDurationSeconds,
            Instant lastCallAt,
            Instant lastActivityAt,
            Instant createdAt) {}

    public record OpportunitySummaryMetrics(
            long totalClients,
            long totalDeals,
            long openDeals,
            long closedWonDeals,
            long closedLostDeals,
            long closedDeals,
            long reopenedDeals,
            double conversionRatePercent,
            BigDecimal totalPipelineValue,
            BigDecimal closedWonValue,
            String currency) {}

    public record OpportunitiesPageResponse(
            List<OpportunityListItem> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            String dateBasis,
            boolean phoneMaskingApplied,
            OpportunitySummaryMetrics summary) {}

    public record OpportunityDetailView(
            UUID id,
            UUID contactId,
            String contactName,
            String contactPhone,
            boolean phoneMasked,
            UUID ownerUserId,
            String ownerName,
            String title,
            OpportunityStatus status,
            BigDecimal amount,
            String currency,
            LocalDate expectedCloseDate,
            Instant actualCloseAt,
            String closeReason,
            String notes,
            int closeCount,
            Instant lastActivityAt,
            Instant createdAt,
            List<StatusHistoryView> history) {}
}
