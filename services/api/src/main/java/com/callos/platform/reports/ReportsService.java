package com.callos.platform.reports;

import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.calls.CallType;
import com.callos.platform.calls.PhoneNumberUtils;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.reports.ExcludedPhoneNumberService.ExcludedMatcher;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TenantAccessService.ScopeContext;
import jakarta.persistence.criteria.Predicate;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Evaluates all Phase 5 approved reporting metrics, employee summaries, timezone-aligned
 * breakdowns (RPT-001..012), and call-history views from a single consistent query scope.
 */
@Service
public class ReportsService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    private final CallEventRepository callEventRepository;
    private final ExcludedPhoneNumberService excludedPhoneService;
    private final TenantAccessService tenantAccessService;
    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;

    public ReportsService(
            CallEventRepository callEventRepository,
            ExcludedPhoneNumberService excludedPhoneService,
            TenantAccessService tenantAccessService,
            UserRepository userRepository,
            DeviceRepository deviceRepository) {
        this.callEventRepository = callEventRepository;
        this.excludedPhoneService = excludedPhoneService;
        this.tenantAccessService = tenantAccessService;
        this.userRepository = userRepository;
        this.deviceRepository = deviceRepository;
    }

    @Transactional(readOnly = true)
    public SummaryReportResponse getSummaryReport(
            AuthenticatedPrincipal principal, ReportFilter filter) {
        TenantAccessService.ScopeContext scope = resolveReportScope(principal, filter.employeeUserId());
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        ZoneId orgZone = ZoneId.of(org.getTimezone());
        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);

        FilteredCallsResult loaded = loadFilteredCalls(org, scope, filter, orgZone);
        List<CallEventEntity> calls = loaded.calls();

        Set<UUID> userIds = calls.stream().map(CallEventEntity::getEmployeeUserId).collect(Collectors.toSet());
        Map<UUID, UserEntity> usersById = loadUsersById(userIds);

        AggregateMetrics kpis = computeAggregateMetrics(calls, org, orgZone);
        List<CallTypeSummaryRow> callTypeRows = computeCallTypeRows(calls);
        List<EmployeeSummaryRow> employeeRows = computeEmployeeSummaries(calls, usersById, org, orgZone);
        List<DayBreakdownRow> dayRows = computeDayWise(calls, orgZone);
        List<HourBreakdownRow> hourRows = computeHourly(calls, orgZone);
        List<MonthBreakdownRow> monthRows = computeMonthly(calls, orgZone);
        List<ReportCallItem> neverAttendedList = computeNeverAttendedItems(calls, usersById, maskNumbers);
        List<ReportCallItem> notPickedUpList = computeNotPickedUpItems(calls, usersById, maskNumbers);
        List<UniqueClientRow> uniqueClientRows = computeUniqueClientRows(calls, maskNumbers);

        int netShiftMinutes = Math.max(
                0,
                (int) Duration.between(org.getWorkingStartTime(), org.getWorkingEndTime()).toMinutes()
                        - org.getBreakDurationMinutes());

        String workingWindowDesc = String.format(
                "%s–%s (%s, %d min break, %d min net shift)",
                org.getWorkingStartTime(),
                org.getWorkingEndTime(),
                org.getTimezone(),
                org.getBreakDurationMinutes(),
                netShiftMinutes);

        return new SummaryReportResponse(
                org.getTimezone(),
                workingWindowDesc,
                loaded.excludedApplied(),
                loaded.excludedOmittedCount(),
                maskNumbers,
                kpis,
                callTypeRows,
                employeeRows,
                dayRows,
                hourRows,
                monthRows,
                neverAttendedList,
                notPickedUpList,
                uniqueClientRows);
    }

    @Transactional(readOnly = true)
    public CallHistoryReportPage getCallHistoryReport(
            AuthenticatedPrincipal principal, ReportFilter filter, int page, int size) {
        ScopeContext scope = resolveReportScope(principal, filter.employeeUserId());
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        ZoneId orgZone = ZoneId.of(org.getTimezone());
        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);

        FilteredCallsResult loaded = loadFilteredCalls(org, scope, filter, orgZone);
        List<CallEventEntity> allCalls = loaded.calls();

        int boundedPage = Math.max(0, page);
        int boundedSize = Math.min(Math.max(1, size), 100);
        int fromIdx = Math.min(boundedPage * boundedSize, allCalls.size());
        int toIdx = Math.min(fromIdx + boundedSize, allCalls.size());
        List<CallEventEntity> slice = allCalls.subList(fromIdx, toIdx);

        Map<UUID, UserEntity> employees = loadUsersById(
                slice.stream().map(CallEventEntity::getEmployeeUserId).collect(Collectors.toSet()));
        Map<UUID, DeviceEntity> devices = loadDevicesById(
                slice.stream().map(CallEventEntity::getDeviceId).collect(Collectors.toSet()));

        List<CallHistoryItem> items = slice.stream()
                .map(c -> {
                    UserEntity emp = employees.get(c.getEmployeeUserId());
                    DeviceEntity dev = devices.get(c.getDeviceId());
                    String phone = maskNumbers
                            ? PhoneNumberUtils.maskPhoneNumber(c.getPhoneOriginal())
                            : c.getPhoneOriginal();
                    return new CallHistoryItem(
                            c.getId(),
                            c.getEventTimestamp(),
                            c.getCallType(),
                            phone,
                            c.getContactNameSnapshot(),
                            c.getEmployeeUserId(),
                            emp != null ? emp.getFullName() : "",
                            c.getDurationSeconds(),
                            c.getSimSource(),
                            dev != null ? dev.getModel() : "",
                            isConnected(c),
                            isInsideWorkingHours(c, org, orgZone),
                            c.getLeadStatus(),
                            c.getDealStatus());
                })
                .toList();

        int totalPages = (int) Math.ceil((double) allCalls.size() / boundedSize);
        return new CallHistoryReportPage(
                items,
                boundedPage,
                boundedSize,
                allCalls.size(),
                totalPages,
                org.getTimezone(),
                loaded.excludedOmittedCount(),
                maskNumbers);
    }

    /**
     * Exposed internally for Phase 5 Export builders so report exports guarantee 100% row parity.
     */
    @Transactional(readOnly = true)
    public List<CallEventEntity> loadExportableReportCalls(
            OrganizationEntity org, ScopeContext scope, ReportFilter filter) {
        return loadFilteredCalls(org, scope, filter, ZoneId.of(org.getTimezone())).calls();
    }

    private ScopeContext resolveReportScope(
            AuthenticatedPrincipal principal, UUID requestedEmployeeId) {
        return tenantAccessService.resolveCrmScope(
                principal, Capability.REPORTS_READ, requestedEmployeeId);
    }

    private FilteredCallsResult loadFilteredCalls(
            OrganizationEntity org, ScopeContext scope, ReportFilter filter, ZoneId orgZone) {
        Instant fromInclusive = filter.fromDate() != null
                ? filter.fromDate().atStartOfDay(orgZone).toInstant()
                : null;
        Instant toExclusive = filter.toDate() != null
                ? filter.toDate().plusDays(1).atStartOfDay(orgZone).toInstant()
                : null;

        Specification<CallEventEntity> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), org.getId()));
            if (!scope.organizationWide()) {
                predicates.add(root.get("employeeUserId").in(scope.allowedUserIds()));
            }
            if (filter.employeeUserId() != null) {
                predicates.add(cb.equal(root.get("employeeUserId"), filter.employeeUserId()));
            }
            if (filter.callType() != null) {
                predicates.add(cb.equal(root.get("callType"), filter.callType()));
            }
            if (fromInclusive != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("eventTimestamp"), fromInclusive));
            }
            if (toExclusive != null) {
                predicates.add(cb.lessThan(root.get("eventTimestamp"), toExclusive));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        List<CallEventEntity> raw = callEventRepository.findAll(
                spec, Sort.by(Sort.Direction.DESC, "eventTimestamp"));

        boolean excludeEnabled = filter.excludeConfiguredNumbers() == null
                || Boolean.TRUE.equals(filter.excludeConfiguredNumbers());
        if (!excludeEnabled) {
            return new FilteredCallsResult(raw, false, 0);
        }

        ExcludedMatcher matcher = excludedPhoneService.resolveMatcher(org.getId());
        if (matcher.normalizedNumbers().isEmpty() && matcher.originalNumbers().isEmpty()) {
            return new FilteredCallsResult(raw, true, 0);
        }

        List<CallEventEntity> kept = new ArrayList<>(raw.size());
        long omitted = 0;
        for (CallEventEntity call : raw) {
            if (matcher.matches(call)) {
                omitted++;
            } else {
                kept.add(call);
            }
        }
        return new FilteredCallsResult(kept, true, omitted);
    }

    AggregateMetrics computeAggregateMetrics(
            List<CallEventEntity> calls, OrganizationEntity org, ZoneId orgZone) {
        long total = calls.size();
        long connected = 0;
        long connectedDur = 0;
        long totalDur = 0;
        long notPickedUp = 0;
        long workingCalls = 0;
        long workingDur = 0;
        long nonWorkingCalls = 0;
        long nonWorkingDur = 0;
        Set<String> uniqueClientKeys = new HashSet<>();
        Map<String, Instant> latestConnectedByClient = new HashMap<>();

        for (CallEventEntity c : calls) {
            String key = clientKey(c);
            uniqueClientKeys.add(key);
            int dur = c.getDurationSeconds() != null ? Math.max(0, c.getDurationSeconds()) : 0;
            totalDur += dur;

            if (isConnected(c)) {
                connected++;
                connectedDur += dur;
                latestConnectedByClient.merge(
                        key, c.getEventTimestamp(), (a, b) -> a.isAfter(b) ? a : b);
            } else if (c.getCallType() == CallType.OUTGOING) {
                notPickedUp++;
            }

            if (isInsideWorkingHours(c, org, orgZone)) {
                workingCalls++;
                workingDur += dur;
            } else {
                nonWorkingCalls++;
                nonWorkingDur += dur;
            }
        }

        long neverAttended = countNeverAttended(calls, latestConnectedByClient);
        long avgConnected = connected > 0 ? Math.round((double) connectedDur / connected) : 0;

        return new AggregateMetrics(
                total,
                connected,
                neverAttended,
                notPickedUp,
                uniqueClientKeys.size(),
                totalDur,
                avgConnected,
                workingCalls,
                workingDur,
                nonWorkingCalls,
                nonWorkingDur);
    }

    private long countNeverAttended(
            List<CallEventEntity> calls, Map<String, Instant> latestConnectedByClient) {
        long count = 0;
        for (CallEventEntity c : calls) {
            if (isUnattendedInbound(c)) {
                Instant latestConnected = latestConnectedByClient.get(clientKey(c));
                if (latestConnected == null || !latestConnected.isAfter(c.getEventTimestamp())) {
                    count++;
                }
            }
        }
        return count;
    }

    private List<CallTypeSummaryRow> computeCallTypeRows(List<CallEventEntity> calls) {
        Map<CallType, long[]> stats = new EnumMap<>(CallType.class);
        for (CallType type : CallType.values()) {
            stats.put(type, new long[] {0L, 0L});
        }
        for (CallEventEntity c : calls) {
            long[] bucket = stats.get(c.getCallType());
            bucket[0]++;
            bucket[1] += c.getDurationSeconds() != null ? Math.max(0, c.getDurationSeconds()) : 0;
        }
        List<CallTypeSummaryRow> rows = new ArrayList<>();
        for (CallType type : CallType.values()) {
            long[] bucket = stats.get(type);
            rows.add(new CallTypeSummaryRow(type, bucket[0], bucket[1]));
        }
        return rows;
    }

    private List<EmployeeSummaryRow> computeEmployeeSummaries(
            List<CallEventEntity> calls,
            Map<UUID, UserEntity> usersById,
            OrganizationEntity org,
            ZoneId orgZone) {
        Map<UUID, List<CallEventEntity>> byEmployee =
                calls.stream().collect(Collectors.groupingBy(CallEventEntity::getEmployeeUserId));
        List<EmployeeSummaryRow> rows = new ArrayList<>();
        for (Map.Entry<UUID, List<CallEventEntity>> entry : byEmployee.entrySet()) {
            UUID empId = entry.getKey();
            List<CallEventEntity> empCalls = entry.getValue();
            AggregateMetrics m = computeAggregateMetrics(empCalls, org, orgZone);
            long incoming = empCalls.stream().filter(c -> c.getCallType() == CallType.INCOMING).count();
            long outgoing = empCalls.stream().filter(c -> c.getCallType() == CallType.OUTGOING).count();
            long missed = empCalls.stream().filter(c -> c.getCallType() == CallType.MISSED).count();
            long rejected = empCalls.stream().filter(c -> c.getCallType() == CallType.REJECTED).count();
            long blocked = empCalls.stream().filter(c -> c.getCallType() == CallType.BLOCKED).count();

            UserEntity user = usersById.get(empId);
            rows.add(new EmployeeSummaryRow(
                    empId,
                    user != null ? user.getFullName() : "",
                    m.totalCalls(),
                    m.totalDurationSeconds(),
                    m.connectedCalls(),
                    m.avgConnectedDurationSeconds(),
                    m.neverAttendedCount(),
                    m.notPickedUpByClientCount(),
                    m.uniqueClients(),
                    m.workingHoursCalls(),
                    m.workingHoursDurationSeconds(),
                    m.nonWorkingHoursCalls(),
                    m.nonWorkingHoursDurationSeconds(),
                    incoming,
                    outgoing,
                    missed,
                    rejected,
                    blocked));
        }
        rows.sort(Comparator.comparingLong(EmployeeSummaryRow::totalCalls).reversed()
                .thenComparing(EmployeeSummaryRow::employeeName));
        return rows;
    }

    private List<DayBreakdownRow> computeDayWise(List<CallEventEntity> calls, ZoneId orgZone) {
        Map<LocalDate, List<CallEventEntity>> byDay = new TreeMap<>();
        for (CallEventEntity c : calls) {
            LocalDate day = c.getEventTimestamp().atZone(orgZone).toLocalDate();
            byDay.computeIfAbsent(day, k -> new ArrayList<>()).add(c);
        }
        List<DayBreakdownRow> rows = new ArrayList<>();
        for (Map.Entry<LocalDate, List<CallEventEntity>> entry : byDay.entrySet()) {
            List<CallEventEntity> list = entry.getValue();
            long connected = list.stream().filter(ReportsService::isConnected).count();
            long dur = list.stream().mapToLong(c -> c.getDurationSeconds() != null ? c.getDurationSeconds() : 0).sum();
            rows.add(new DayBreakdownRow(DATE_FMT.format(entry.getKey()), list.size(), connected, dur));
        }
        return rows;
    }

    private List<HourBreakdownRow> computeHourly(List<CallEventEntity> calls, ZoneId orgZone) {
        long[] totalPerHour = new long[24];
        long[] connPerHour = new long[24];
        long[] durPerHour = new long[24];
        for (CallEventEntity c : calls) {
            int hr = c.getEventTimestamp().atZone(orgZone).getHour();
            totalPerHour[hr]++;
            if (isConnected(c)) connPerHour[hr]++;
            durPerHour[hr] += c.getDurationSeconds() != null ? Math.max(0, c.getDurationSeconds()) : 0;
        }
        List<HourBreakdownRow> rows = new ArrayList<>(24);
        for (int h = 0; h < 24; h++) {
            rows.add(new HourBreakdownRow(
                    h, String.format("%02d:00", h), totalPerHour[h], connPerHour[h], durPerHour[h]));
        }
        return rows;
    }

    private List<MonthBreakdownRow> computeMonthly(List<CallEventEntity> calls, ZoneId orgZone) {
        Map<YearMonth, List<CallEventEntity>> byMonth = new TreeMap<>();
        for (CallEventEntity c : calls) {
            YearMonth ym = YearMonth.from(c.getEventTimestamp().atZone(orgZone));
            byMonth.computeIfAbsent(ym, k -> new ArrayList<>()).add(c);
        }
        List<MonthBreakdownRow> rows = new ArrayList<>();
        for (Map.Entry<YearMonth, List<CallEventEntity>> entry : byMonth.entrySet()) {
            List<CallEventEntity> list = entry.getValue();
            long connected = list.stream().filter(ReportsService::isConnected).count();
            long dur = list.stream().mapToLong(c -> c.getDurationSeconds() != null ? c.getDurationSeconds() : 0).sum();
            long clients = list.stream().map(ReportsService::clientKey).distinct().count();
            rows.add(new MonthBreakdownRow(entry.getKey().toString(), list.size(), connected, dur, clients));
        }
        return rows;
    }

    private List<ReportCallItem> computeNeverAttendedItems(
            List<CallEventEntity> calls, Map<UUID, UserEntity> usersById, boolean maskNumbers) {
        Map<String, Instant> latestConnected = new HashMap<>();
        for (CallEventEntity c : calls) {
            if (isConnected(c)) {
                latestConnected.merge(
                        clientKey(c), c.getEventTimestamp(), (a, b) -> a.isAfter(b) ? a : b);
            }
        }
        List<ReportCallItem> out = new ArrayList<>();
        for (CallEventEntity c : calls) {
            if (isUnattendedInbound(c)) {
                Instant connTs = latestConnected.get(clientKey(c));
                if (connTs == null || !connTs.isAfter(c.getEventTimestamp())) {
                    UserEntity emp = usersById.get(c.getEmployeeUserId());
                    out.add(new ReportCallItem(
                            c.getId(),
                            c.getEventTimestamp(),
                            c.getCallType(),
                            maskNumbers
                                    ? PhoneNumberUtils.maskPhoneNumber(c.getPhoneOriginal())
                                    : c.getPhoneOriginal(),
                            c.getContactNameSnapshot(),
                            emp != null ? emp.getFullName() : ""));
                    if (out.size() >= 100) break;
                }
            }
        }
        return out;
    }

    private List<ReportCallItem> computeNotPickedUpItems(
            List<CallEventEntity> calls, Map<UUID, UserEntity> usersById, boolean maskNumbers) {
        List<ReportCallItem> out = new ArrayList<>();
        for (CallEventEntity c : calls) {
            if (c.getCallType() == CallType.OUTGOING && !isConnected(c)) {
                UserEntity emp = usersById.get(c.getEmployeeUserId());
                out.add(new ReportCallItem(
                        c.getId(),
                        c.getEventTimestamp(),
                        c.getCallType(),
                        maskNumbers
                                ? PhoneNumberUtils.maskPhoneNumber(c.getPhoneOriginal())
                                : c.getPhoneOriginal(),
                        c.getContactNameSnapshot(),
                        emp != null ? emp.getFullName() : ""));
                if (out.size() >= 100) break;
            }
        }
        return out;
    }

    private List<UniqueClientRow> computeUniqueClientRows(
            List<CallEventEntity> calls, boolean maskNumbers) {
        Map<String, List<CallEventEntity>> byClient = new LinkedHashMap<>();
        for (CallEventEntity c : calls) {
            byClient.computeIfAbsent(clientKey(c), k -> new ArrayList<>()).add(c);
        }
        List<UniqueClientRow> out = new ArrayList<>();
        for (Map.Entry<String, List<CallEventEntity>> entry : byClient.entrySet()) {
            List<CallEventEntity> group = entry.getValue();
            CallEventEntity latest = group.get(0);
            long connected = group.stream().filter(ReportsService::isConnected).count();
            long totalDur = group.stream().mapToLong(c -> c.getDurationSeconds() != null ? c.getDurationSeconds() : 0).sum();
            String phone = maskNumbers
                    ? PhoneNumberUtils.maskPhoneNumber(latest.getPhoneOriginal())
                    : latest.getPhoneOriginal();
            out.add(new UniqueClientRow(
                    entry.getKey(),
                    latest.getContactNameSnapshot() != null ? latest.getContactNameSnapshot() : phone,
                    phone,
                    group.size(),
                    connected,
                    totalDur,
                    latest.getEventTimestamp()));
            if (out.size() >= 200) break;
        }
        return out;
    }

    static boolean isConnected(CallEventEntity call) {
        return (call.getCallType() == CallType.INCOMING || call.getCallType() == CallType.OUTGOING)
                && call.getDurationSeconds() != null
                && call.getDurationSeconds() > 0;
    }

    static boolean isUnattendedInbound(CallEventEntity call) {
        if (call.getCallType() == CallType.MISSED || call.getCallType() == CallType.REJECTED) {
            return true;
        }
        return call.getCallType() == CallType.INCOMING && !isConnected(call);
    }

    static String clientKey(CallEventEntity call) {
        if (call.getContactId() != null) {
            return "C:" + call.getContactId();
        }
        if (call.getPhoneNormalized() != null && !call.getPhoneNormalized().isBlank()) {
            return "P:" + call.getPhoneNormalized();
        }
        return "R:" + call.getPhoneOriginal();
    }

    static boolean isInsideWorkingHours(
            CallEventEntity call, OrganizationEntity org, ZoneId orgZone) {
        LocalTime localTime = call.getEventTimestamp().atZone(orgZone).toLocalTime();
        LocalTime start = org.getWorkingStartTime();
        LocalTime end = org.getWorkingEndTime();
        if (!end.isBefore(start)) {
            return !localTime.isBefore(start) && localTime.isBefore(end);
        }
        return !localTime.isBefore(start) || localTime.isBefore(end);
    }

    private Map<UUID, UserEntity> loadUsersById(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));
    }

    private Map<UUID, DeviceEntity> loadDevicesById(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return deviceRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(DeviceEntity::getId, d -> d));
    }

    private record FilteredCallsResult(
            List<CallEventEntity> calls, boolean excludedApplied, long excludedOmittedCount) {}

    public record ReportFilter(
            LocalDate fromDate,
            LocalDate toDate,
            UUID employeeUserId,
            CallType callType,
            Boolean excludeConfiguredNumbers) {}

    public record AggregateMetrics(
            long totalCalls,
            long connectedCalls,
            long neverAttendedCount,
            long notPickedUpByClientCount,
            long uniqueClients,
            long totalDurationSeconds,
            long avgConnectedDurationSeconds,
            long workingHoursCalls,
            long workingHoursDurationSeconds,
            long nonWorkingHoursCalls,
            long nonWorkingHoursDurationSeconds) {}

    public record CallTypeSummaryRow(CallType callType, long count, long totalDurationSeconds) {}

    public record EmployeeSummaryRow(
            UUID employeeUserId,
            String employeeName,
            long totalCalls,
            long totalDurationSeconds,
            long connectedCalls,
            long avgConnectedDurationSeconds,
            long neverAttendedCount,
            long notPickedUpByClientCount,
            long uniqueClients,
            long workingHoursCalls,
            long workingHoursDurationSeconds,
            long nonWorkingHoursCalls,
            long nonWorkingHoursDurationSeconds,
            long incomingCalls,
            long outgoingCalls,
            long missedCalls,
            long rejectedCalls,
            long blockedCalls) {}

    public record DayBreakdownRow(
            String date, long totalCalls, long connectedCalls, long totalDurationSeconds) {}

    public record HourBreakdownRow(
            int hour, String hourLabel, long totalCalls, long connectedCalls, long totalDurationSeconds) {}

    public record MonthBreakdownRow(
            String month,
            long totalCalls,
            long connectedCalls,
            long totalDurationSeconds,
            long uniqueClients) {}

    public record ReportCallItem(
            UUID callEventId,
            Instant eventTimestamp,
            CallType callType,
            String phoneNumber,
            String contactName,
            String employeeName) {}

    public record UniqueClientRow(
            String clientKey,
            String displayName,
            String phoneNumber,
            long totalCalls,
            long connectedCalls,
            long totalDurationSeconds,
            Instant lastCallAt) {}

    public record SummaryReportResponse(
            String timezone,
            String workingWindowDescription,
            boolean excludedNumbersApplied,
            long excludedCallsOmitted,
            boolean phoneMaskingApplied,
            AggregateMetrics kpis,
            List<CallTypeSummaryRow> callTypeBreakdown,
            List<EmployeeSummaryRow> employeeSummaries,
            List<DayBreakdownRow> dayWiseBreakdown,
            List<HourBreakdownRow> hourlyBreakdown,
            List<MonthBreakdownRow> monthlyBreakdown,
            List<ReportCallItem> neverAttendedCalls,
            List<ReportCallItem> notPickedUpCalls,
            List<UniqueClientRow> uniqueClientsList) {}

    public record CallHistoryItem(
            UUID id,
            Instant eventTimestamp,
            CallType callType,
            String phoneNumber,
            String contactName,
            UUID employeeUserId,
            String employeeName,
            Integer durationSeconds,
            String source,
            String deviceModel,
            boolean connected,
            boolean insideWorkingHours,
            String leadStatus,
            String dealStatus) {}

    public record CallHistoryReportPage(
            List<CallHistoryItem> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            String timezone,
            long excludedCallsOmitted,
            boolean phoneMaskingApplied) {}
}
