package com.callos.platform.calls;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.events.PlatformBusinessEvent;
import com.callos.platform.events.PlatformEventPublisher;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TenantAccessService.ScopeContext;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 * Provides RBAC-scoped Call Logs search, filtering, sorting, pagination, detail view,
 * phone masking (CALL-016), filtered CSV export (CALL-007/CALL-015), and audited amendments (CALL-017).
 */
@Service
public class CallLogService {

    private static final Set<String> ALLOWED_SORT_FIELDS =
            Set.of("eventTimestamp", "durationSeconds", "callType", "phoneOriginal");
    private static final Set<String> ALLOWED_AMENDMENT_FIELDS =
            Set.of("callType", "durationSeconds", "simSource", "phoneOriginal", "notesCorrection");
    private static final int MAX_SYNC_CSV_EXPORT_ROWS = 5000;
    private static final DateTimeFormatter EXPORT_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z");

    private final CallEventRepository callEventRepository;
    private final CallEventAmendmentRepository amendmentRepository;
    private final TenantAccessService tenantAccessService;
    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final AuditService auditService;
    private final PlatformEventPublisher eventPublisher;

    public CallLogService(
            CallEventRepository callEventRepository,
            CallEventAmendmentRepository amendmentRepository,
            TenantAccessService tenantAccessService,
            UserRepository userRepository,
            DeviceRepository deviceRepository,
            AuditService auditService) {
        this(
                callEventRepository,
                amendmentRepository,
                tenantAccessService,
                userRepository,
                deviceRepository,
                auditService,
                PlatformEventPublisher.noop());
    }

    @Autowired
    public CallLogService(
            CallEventRepository callEventRepository,
            CallEventAmendmentRepository amendmentRepository,
            TenantAccessService tenantAccessService,
            UserRepository userRepository,
            DeviceRepository deviceRepository,
            AuditService auditService,
            PlatformEventPublisher eventPublisher) {
        this.callEventRepository = callEventRepository;
        this.amendmentRepository = amendmentRepository;
        this.tenantAccessService = tenantAccessService;
        this.userRepository = userRepository;
        this.deviceRepository = deviceRepository;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher != null ? eventPublisher : PlatformEventPublisher.noop();
    }

    @Transactional(readOnly = true)
    public CallLogsPageResponse listCalls(
            AuthenticatedPrincipal principal, CallLogFilter filter, int page, int size, String sortBy, String sortDir) {
        ScopeContext scope = tenantAccessService.resolveCallScope(principal, filter.employeeUserId());
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());

        Sort sort = buildSafeSort(sortBy, sortDir);
        int boundedPage = Math.max(0, page);
        int boundedSize = Math.min(Math.max(1, size), 100);

        Specification<CallEventEntity> spec = buildSpecification(principal.activeOrganizationId(), scope, filter);
        Page<CallEventEntity> results = callEventRepository.findAll(spec, PageRequest.of(boundedPage, boundedSize, sort));

        List<CallEventEntity> entities = results.getContent();
        Map<UUID, UserEntity> employeesById = loadUsersById(
                entities.stream().map(CallEventEntity::getEmployeeUserId).collect(Collectors.toSet()));
        Map<UUID, DeviceEntity> devicesById = loadDevicesById(
                entities.stream().map(CallEventEntity::getDeviceId).collect(Collectors.toSet()));

        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);

        List<CallLogItem> items = entities.stream()
                .map(e -> toListItem(
                        e,
                        employeesById.get(e.getEmployeeUserId()),
                        devicesById.get(e.getDeviceId()),
                        maskNumbers))
                .toList();

        boolean hasEnrolledDevice = scope.organizationWide()
                ? deviceRepository.existsByOrganizationId(org.getId())
                : deviceRepository.existsByOrganizationIdAndUserId(org.getId(), principal.userId());

        return new CallLogsPageResponse(
                items,
                results.getNumber(),
                results.getSize(),
                results.getTotalElements(),
                results.getTotalPages(),
                hasEnrolledDevice,
                maskNumbers);
    }

    @Transactional(readOnly = true)
    public CallDetailView getCallDetail(AuthenticatedPrincipal principal, UUID callEventId) {
        UUID orgId = principal.activeOrganizationId();
        ScopeContext scope = tenantAccessService.resolveCallScope(principal, null);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(orgId);

        CallEventEntity event = callEventRepository
                .findByIdAndOrganizationId(callEventId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Call record not found"));

        enforceSingleCallAccess(scope, event);

        UserEntity employee = userRepository.findById(event.getEmployeeUserId()).orElse(null);
        DeviceEntity device = deviceRepository.findByIdAndOrganizationId(event.getDeviceId(), orgId).orElse(null);

        List<CallEventAmendmentEntity> amendments =
                amendmentRepository.findByOrganizationIdAndCallEventIdOrderByCreatedAtDesc(orgId, event.getId());
        Set<UUID> amendmentActors = amendments.stream()
                .map(CallEventAmendmentEntity::getAmendedByUserId)
                .collect(Collectors.toSet());
        Map<UUID, UserEntity> actorsById = loadUsersById(amendmentActors);

        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);
        String phoneDisplay = maskNumbers
                ? PhoneNumberUtils.maskPhoneNumber(event.getPhoneOriginal())
                : event.getPhoneOriginal();
        String normalizedDisplay = maskNumbers && event.getPhoneNormalized() != null
                ? PhoneNumberUtils.maskPhoneNumber(event.getPhoneNormalized())
                : event.getPhoneNormalized();

        List<AmendmentView> amendmentViews = amendments.stream()
                .map(a -> {
                    UserEntity actor = actorsById.get(a.getAmendedByUserId());
                    return new AmendmentView(
                            a.getId(),
                            a.getFieldName(),
                            a.getPreviousValue(),
                            a.getAmendedValue(),
                            a.getReason(),
                            a.getAmendedByUserId(),
                            actor != null ? actor.getFullName() : "",
                            a.getCreatedAt());
                })
                .toList();

        return new CallDetailView(
                event.getId(),
                event.getClientEventUuid(),
                event.getCallType(),
                phoneDisplay,
                normalizedDisplay,
                maskNumbers,
                event.getEventTimestamp(),
                event.getDeviceTimezoneOffset(),
                event.getDurationSeconds(),
                event.getSimSource(),
                event.getSyncSource(),
                event.getSchemaVersion(),
                event.getEmployeeUserId(),
                employee != null ? employee.getFullName() : "",
                employee != null ? employee.getEmail() : "",
                event.getDeviceId(),
                device != null ? device.getModel() : "",
                device != null ? device.getOsVersion() : "",
                event.getContactId(),
                event.getContactNameSnapshot(),
                event.getLeadStatus(),
                event.getDealStatus(),
                event.getNotesPreview(),
                event.isRecordingAvailable(),
                event.getIngestedAt(),
                amendmentViews);
    }

    @Transactional
    public AmendmentView addAmendment(
            AuthenticatedPrincipal principal,
            UUID callEventId,
            AddAmendmentCommand cmd,
            String ipAddress) {
        if (!principal.hasCapability(Capability.CALLS_READ_ORGANIZATION)
                && !principal.hasCapability(Capability.CALLS_READ_TEAM)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "You do not have permission to record call amendments");
        }
        String fieldName = cmd.fieldName().trim();
        if (!ALLOWED_AMENDMENT_FIELDS.contains(fieldName)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AMENDMENT_FIELD",
                    "Unsupported amendment field");
        }

        UUID orgId = principal.activeOrganizationId();
        ScopeContext scope = tenantAccessService.resolveCallScope(principal, null);
        CallEventEntity event = callEventRepository
                .findByIdAndOrganizationId(callEventId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Call record not found"));

        enforceSingleCallAccess(scope, event);

        String previousValue = resolvePreviousFieldValue(event, fieldName);
        Instant now = Instant.now();
        CallEventAmendmentEntity amendment = new CallEventAmendmentEntity(
                UUID.randomUUID(),
                orgId,
                event.getId(),
                fieldName,
                previousValue,
                cmd.amendedValue().trim(),
                cmd.reason().trim(),
                principal.userId(),
                now);
        amendmentRepository.save(amendment);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "CALL_AMENDED",
                "CallEvent",
                event.getId().toString(),
                Map.of("fieldName", fieldName, "reason", cmd.reason().trim()),
                ipAddress);

        eventPublisher.publish(new PlatformBusinessEvent(
                orgId,
                "call.updated",
                "CallEvent",
                event.getId(),
                principal.userId(),
                Map.of(
                        "callEventId", event.getId().toString(),
                        "updateType", "AMENDMENT",
                        "fieldName", fieldName),
                now));

        return new AmendmentView(
                amendment.getId(),
                amendment.getFieldName(),
                amendment.getPreviousValue(),
                amendment.getAmendedValue(),
                amendment.getReason(),
                principal.userId(),
                principal.fullName(),
                amendment.getCreatedAt());
    }

    @Transactional
    public String exportFilteredCsv(
            AuthenticatedPrincipal principal, CallLogFilter filter, String sortBy, String sortDir, String ipAddress) {
        if (!principal.hasCapability(Capability.EXPORTS_CREATE)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "You do not have permission to export call logs");
        }
        ScopeContext scope = tenantAccessService.resolveCallScope(principal, filter.employeeUserId());
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        Sort sort = buildSafeSort(sortBy, sortDir);

        Specification<CallEventEntity> spec = buildSpecification(org.getId(), scope, filter);
        Page<CallEventEntity> page = callEventRepository.findAll(
                spec, PageRequest.of(0, MAX_SYNC_CSV_EXPORT_ROWS, sort));

        List<CallEventEntity> rows = page.getContent();
        Map<UUID, UserEntity> employeesById = loadUsersById(
                rows.stream().map(CallEventEntity::getEmployeeUserId).collect(Collectors.toSet()));
        Map<UUID, DeviceEntity> devicesById = loadDevicesById(
                rows.stream().map(CallEventEntity::getDeviceId).collect(Collectors.toSet()));

        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);
        ZoneId orgZone = ZoneId.of(org.getTimezone());

        StringBuilder csv = new StringBuilder();
        csv.append("Date,Call Type,Phone Number,Contact,Employee,Duration (s),Source,Device,Recording,Lead Status,Deal Status\n");
        for (CallEventEntity row : rows) {
            UserEntity emp = employeesById.get(row.getEmployeeUserId());
            DeviceEntity dev = devicesById.get(row.getDeviceId());
            String phone = maskNumbers
                    ? PhoneNumberUtils.maskPhoneNumber(row.getPhoneOriginal())
                    : row.getPhoneOriginal();
            String formattedDate = EXPORT_TIME_FORMATTER.format(row.getEventTimestamp().atZone(orgZone));

            csv.append(csvCell(formattedDate)).append(',')
                    .append(csvCell(row.getCallType().name())).append(',')
                    .append(csvCell(phone)).append(',')
                    .append(csvCell(row.getContactNameSnapshot() != null ? row.getContactNameSnapshot() : ""))
                    .append(',')
                    .append(csvCell(emp != null ? emp.getFullName() : "")).append(',')
                    .append(row.getDurationSeconds() != null ? row.getDurationSeconds() : "").append(',')
                    .append(csvCell(row.getSimSource() != null ? row.getSimSource() : "")).append(',')
                    .append(csvCell(dev != null ? dev.getModel() : "")).append(',')
                    .append(row.isRecordingAvailable() ? "Available" : "Unavailable").append(',')
                    .append(csvCell(row.getLeadStatus() != null ? row.getLeadStatus() : "")).append(',')
                    .append(csvCell(row.getDealStatus() != null ? row.getDealStatus() : "")).append('\n');
        }

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "CALL_LOGS_EXPORTED",
                "CallEvent",
                null,
                Map.of("exportedRows", rows.size(), "masked", maskNumbers),
                ipAddress);

        return csv.toString();
    }

    private void enforceSingleCallAccess(ScopeContext scope, CallEventEntity event) {
        tenantAccessService.enforceOwnerAccess(scope, event.getEmployeeUserId(), "call record");
    }

    private Specification<CallEventEntity> buildSpecification(
            UUID organizationId, ScopeContext scope, CallLogFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), organizationId));

            if (!scope.organizationWide()) {
                predicates.add(root.get("employeeUserId").in(scope.allowedUserIds()));
            }
            if (filter.employeeUserId() != null) {
                predicates.add(cb.equal(root.get("employeeUserId"), filter.employeeUserId()));
            }
            if (filter.callType() != null) {
                predicates.add(cb.equal(root.get("callType"), filter.callType()));
            }
            if (filter.deviceId() != null) {
                predicates.add(cb.equal(root.get("deviceId"), filter.deviceId()));
            }
            if (filter.recordingAvailable() != null) {
                predicates.add(cb.equal(root.get("recordingAvailable"), filter.recordingAvailable()));
            }
            if (filter.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("eventTimestamp"), filter.from()));
            }
            if (filter.to() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("eventTimestamp"), filter.to()));
            }
            if (filter.leadStatus() != null && !filter.leadStatus().isBlank()) {
                predicates.add(cb.equal(root.get("leadStatus"), filter.leadStatus().trim()));
            }
            if (filter.dealStatus() != null && !filter.dealStatus().isBlank()) {
                predicates.add(cb.equal(root.get("dealStatus"), filter.dealStatus().trim()));
            }
            if (filter.search() != null && !filter.search().isBlank()) {
                String pattern = "%" + filter.search().trim().toLowerCase(Locale.ROOT) + "%";
                Predicate phoneOrigLike = cb.like(cb.lower(root.get("phoneOriginal")), pattern);
                Predicate phoneNormLike = cb.like(cb.lower(cb.coalesce(root.get("phoneNormalized"), "")), pattern);
                Predicate contactLike = cb.like(cb.lower(cb.coalesce(root.get("contactNameSnapshot"), "")), pattern);
                predicates.add(cb.or(phoneOrigLike, phoneNormLike, contactLike));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private Sort buildSafeSort(String sortBy, String sortDir) {
        String field = (sortBy == null || sortBy.isBlank()) ? "eventTimestamp" : sortBy.trim();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT_FIELD", "Unsupported sort column");
        }
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(direction, field).and(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    private Map<UUID, UserEntity> loadUsersById(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));
    }

    private Map<UUID, DeviceEntity> loadDevicesById(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return deviceRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(DeviceEntity::getId, d -> d));
    }

    private String resolvePreviousFieldValue(CallEventEntity event, String fieldName) {
        return switch (fieldName) {
            case "callType" -> event.getCallType().name();
            case "durationSeconds" ->
                    event.getDurationSeconds() == null ? null : String.valueOf(event.getDurationSeconds());
            case "simSource" -> event.getSimSource();
            case "phoneOriginal" -> event.getPhoneOriginal();
            case "notesCorrection" -> event.getNotesPreview();
            default -> null;
        };
    }

    private CallLogItem toListItem(
            CallEventEntity event, UserEntity employee, DeviceEntity device, boolean maskNumbers) {
        String phoneDisplay = maskNumbers
                ? PhoneNumberUtils.maskPhoneNumber(event.getPhoneOriginal())
                : event.getPhoneOriginal();
        String normalizedDisplay = maskNumbers && event.getPhoneNormalized() != null
                ? PhoneNumberUtils.maskPhoneNumber(event.getPhoneNormalized())
                : event.getPhoneNormalized();

        return new CallLogItem(
                event.getId(),
                event.getEventTimestamp(),
                event.getCallType(),
                phoneDisplay,
                normalizedDisplay,
                maskNumbers,
                event.getContactId(),
                event.getContactNameSnapshot(),
                event.getEmployeeUserId(),
                employee != null ? employee.getFullName() : "",
                event.getDurationSeconds(),
                event.getSimSource(),
                event.getDeviceId(),
                device != null ? device.getModel() : "",
                event.isRecordingAvailable(),
                event.getLeadStatus(),
                event.getNextFollowUpAt(),
                event.getNotesPreview(),
                event.getDealStatus());
    }

    public static String csvCell(String raw) {
        String safe = raw == null ? "" : raw;
        if (!safe.isEmpty()) {
            char first = safe.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@') {
                safe = "'" + safe;
            }
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    public record CallLogFilter(
            String search,
            Instant from,
            Instant to,
            UUID employeeUserId,
            CallType callType,
            UUID deviceId,
            Boolean recordingAvailable,
            String leadStatus,
            String dealStatus) {}

    public record CallLogItem(
            UUID id,
            Instant eventTimestamp,
            CallType callType,
            String phoneNumber,
            String phoneNormalized,
            boolean phoneMasked,
            UUID contactId,
            String contactName,
            UUID employeeUserId,
            String employeeName,
            Integer durationSeconds,
            String source,
            UUID deviceId,
            String deviceModel,
            boolean recordingAvailable,
            String leadStatus,
            Instant nextFollowUpAt,
            String notesPreview,
            String dealStatus) {}

    public record CallLogsPageResponse(
            List<CallLogItem> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean hasEnrolledDevice,
            boolean phoneMaskingApplied) {}

    public record AmendmentView(
            UUID id,
            String fieldName,
            String previousValue,
            String amendedValue,
            String reason,
            UUID amendedByUserId,
            String amendedByName,
            Instant createdAt) {}

    public record CallDetailView(
            UUID id,
            UUID clientEventUuid,
            CallType callType,
            String phoneNumber,
            String phoneNormalized,
            boolean phoneMasked,
            Instant eventTimestamp,
            String deviceTimezoneOffset,
            Integer durationSeconds,
            String source,
            String syncSource,
            String schemaVersion,
            UUID employeeUserId,
            String employeeName,
            String employeeEmail,
            UUID deviceId,
            String deviceModel,
            String deviceOsVersion,
            UUID contactId,
            String contactName,
            String leadStatus,
            String dealStatus,
            String notesPreview,
            boolean recordingAvailable,
            Instant ingestedAt,
            List<AmendmentView> amendments) {}

    public record AddAmendmentCommand(String fieldName, String amendedValue, String reason) {}
}
