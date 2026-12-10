package com.callos.platform.exports;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.PhoneNumberUtils;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.reports.ReportsService;
import com.callos.platform.reports.ReportsService.EmployeeSummaryRow;
import com.callos.platform.reports.ReportsService.ReportFilter;
import com.callos.platform.reports.ReportsService.SummaryReportResponse;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TenantAccessService.ScopeContext;
import com.callos.platform.security.TokenCryptoService;
import com.callos.platform.storage.StoragePort;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates synchronous exports (&lt;= 1,000 rows) and durable asynchronous export jobs
 * (&gt; 1,000 rows up to 100,000 max) backed by private {@link StoragePort} (EXP-001..007, TBD-020).
 */
@Service
public class ExportService {

    private static final Logger log = LoggerFactory.getLogger(ExportService.class);

    public static final int SYNC_ROW_THRESHOLD = 1000;
    public static final int MAX_EXPORT_ROWS = 100_000;
    private static final Duration ARTIFACT_TTL = Duration.ofHours(24);
    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z");

    private final ExportJobRepository exportJobRepository;
    private final ReportsService reportsService;
    private final TenantAccessService tenantAccessService;
    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final StoragePort storagePort;
    private final TokenCryptoService tokenCryptoService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public ExportService(
            ExportJobRepository exportJobRepository,
            ReportsService reportsService,
            TenantAccessService tenantAccessService,
            UserRepository userRepository,
            DeviceRepository deviceRepository,
            StoragePort storagePort,
            TokenCryptoService tokenCryptoService,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this.exportJobRepository = exportJobRepository;
        this.reportsService = reportsService;
        this.tenantAccessService = tenantAccessService;
        this.userRepository = userRepository;
        this.deviceRepository = deviceRepository;
        this.storagePort = storagePort;
        this.tokenCryptoService = tokenCryptoService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ExportExecutionOutcome requestReportExport(
            AuthenticatedPrincipal principal, ExportRequestCommand cmd, String ipAddress) {
        if (!principal.hasCapability(Capability.EXPORTS_CREATE)
                || !principal.hasCapability(Capability.REPORTS_READ)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Missing permission to export reports");
        }

        ExportType type = cmd.exportType() != null ? cmd.exportType() : ExportType.CALL_HISTORY_REPORT;
        ExportFormat format = cmd.format() != null ? cmd.format() : ExportFormat.CSV;
        ReportFilter filter = cmd.filter();

        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.REPORTS_READ, filter.employeeUserId());
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());

        int estimatedRows = estimateRowCount(principal, org, scope, type, filter);
        if (estimatedRows > MAX_EXPORT_ROWS) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EXPORT_LIMIT_EXCEEDED",
                    "Export exceeds the maximum limit of " + MAX_EXPORT_ROWS + " rows");
        }

        if (estimatedRows <= SYNC_ROW_THRESHOLD && !Boolean.TRUE.equals(cmd.forceAsync())) {
            GeneratedPayload payload = buildArtifact(principal, org, scope, type, format, filter);
            auditService.record(
                    org.getId(),
                    principal.userId(),
                    principal.email(),
                    "EXPORT_SYNCHRONOUS_GENERATED",
                    "Export",
                    null,
                    Map.of(
                            "exportType", type.name(),
                            "format", format.name(),
                            "rows", payload.rowCount()),
                    ipAddress);
            return new ExportExecutionOutcome.Immediate(
                    payload.bytes(), payload.fileName(), format.getContentType());
        }

        Instant now = Instant.now();
        UUID jobId = UUID.randomUUID();
        ExportJobEntity job = new ExportJobEntity(
                jobId,
                org.getId(),
                principal.userId(),
                principal.role().name(),
                writeJson(principal.managedTeamIds().stream().map(UUID::toString).toList()),
                type,
                format,
                writeJson(SerializedFilter.from(filter)),
                ExportJobStatus.QUEUED,
                now,
                now);
        exportJobRepository.save(job);

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "EXPORT_JOB_QUEUED",
                "ExportJob",
                jobId.toString(),
                Map.of(
                        "exportType", type.name(),
                        "format", format.name(),
                        "estimatedRows", estimatedRows),
                ipAddress);

        return new ExportExecutionOutcome.Queued(toView(job, principal.fullName()));
    }

    @Transactional(readOnly = true)
    public List<ExportJobView> listJobs(AuthenticatedPrincipal principal) {
        if (!principal.hasCapability(Capability.EXPORTS_CREATE)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Missing exports.create permission");
        }
        UUID orgId = principal.activeOrganizationId();
        boolean orgWide = principal.role() == OrganizationRole.OWNER
                || principal.role() == OrganizationRole.ADMIN;
        List<ExportJobEntity> jobs = orgWide
                ? exportJobRepository.findTop30ByOrganizationIdOrderByCreatedAtDesc(orgId)
                : exportJobRepository.findTop30ByOrganizationIdAndRequestedByUserIdOrderByCreatedAtDesc(
                        orgId, principal.userId());

        Map<UUID, UserEntity> users = userRepository
                .findAllById(jobs.stream().map(ExportJobEntity::getRequestedByUserId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));

        return jobs.stream()
                .map(j -> {
                    UserEntity req = users.get(j.getRequestedByUserId());
                    return toView(j, req != null ? req.getFullName() : "");
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public ExportJobView getJob(AuthenticatedPrincipal principal, UUID jobId) {
        ExportJobEntity job = loadAuthorizedJob(principal, jobId);
        UserEntity req = userRepository.findById(job.getRequestedByUserId()).orElse(null);
        return toView(job, req != null ? req.getFullName() : "");
    }

    @Transactional
    public DownloadUrlView issueExpiringDownloadUrl(AuthenticatedPrincipal principal, UUID jobId) {
        ExportJobEntity job = loadAuthorizedJob(principal, jobId);
        Instant now = Instant.now();
        if (job.getStatus() == ExportJobStatus.COMPLETED
                && job.getExpiresAt() != null
                && job.getExpiresAt().isBefore(now)) {
            markExpiredInternal(job, now);
            throw new ApiException(HttpStatus.GONE, "EXPORT_EXPIRED", "Export download link has expired");
        }
        if (job.getStatus() != ExportJobStatus.COMPLETED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "EXPORT_NOT_READY",
                    "Export job is currently " + job.getStatus());
        }

        String rawToken = tokenCryptoService.generateOpaqueToken();
        job.setDownloadTokenHash(tokenCryptoService.sha256Hex(rawToken));
        job.setUpdatedAt(now);
        exportJobRepository.save(job);

        return new DownloadUrlView(
                "/api/v1/exports/" + job.getId() + "/download?token=" + rawToken,
                job.getFileName(),
                job.getExpiresAt());
    }

    @Transactional
    public DownloadedExportPayload downloadArtifact(
            AuthenticatedPrincipal principal, UUID jobId, String token) {
        ExportJobEntity job = loadAuthorizedJob(principal, jobId);
        Instant now = Instant.now();
        if (job.getStatus() == ExportJobStatus.EXPIRED
                || (job.getExpiresAt() != null && job.getExpiresAt().isBefore(now))) {
            markExpiredInternal(job, now);
            throw new ApiException(HttpStatus.GONE, "EXPORT_EXPIRED", "Export artifact has expired");
        }
        if (job.getStatus() != ExportJobStatus.COMPLETED || job.getDownloadTokenHash() == null) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "EXPORT_NOT_READY", "Export artifact is not ready");
        }
        if (token == null || token.isBlank()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "INVALID_DOWNLOAD_TOKEN", "Download token is required");
        }
        String candidateHash = tokenCryptoService.sha256Hex(token.trim());
        boolean matches = MessageDigest.isEqual(
                candidateHash.getBytes(StandardCharsets.UTF_8),
                job.getDownloadTokenHash().getBytes(StandardCharsets.UTF_8));
        if (!matches) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "INVALID_DOWNLOAD_TOKEN", "Invalid or expired export token");
        }

        byte[] content = storagePort.getObject(job.getStorageObjectKey());
        auditService.record(
                job.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "EXPORT_DOWNLOADED",
                "ExportJob",
                job.getId().toString(),
                Map.of("fileName", job.getFileName()),
                null);
        return new DownloadedExportPayload(content, job.getFileName(), job.getContentType());
    }

    /**
     * Atomically claims up to {@code batchSize} queued jobs using {@code FOR UPDATE SKIP LOCKED}
     * and transitions them to {@link ExportJobStatus#PROCESSING} in a short claiming transaction
     * so concurrent worker replicas never double-process the same job (ADR-004).
     */
    @Transactional
    public List<UUID> claimQueuedJobIds(int batchSize) {
        if (batchSize <= 0) {
            return List.of();
        }
        List<ExportJobEntity> locked = exportJobRepository.lockNextQueuedJobs(batchSize);
        if (locked.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        List<UUID> claimedIds = new ArrayList<>(locked.size());
        for (ExportJobEntity job : locked) {
            job.setStatus(ExportJobStatus.PROCESSING);
            job.setStartedAt(now);
            job.setUpdatedAt(now);
            claimedIds.add(job.getId());
        }
        exportJobRepository.saveAllAndFlush(locked);
        return claimedIds;
    }

    @Transactional
    public void processClaimedJob(UUID jobId) {
        ExportJobEntity job = exportJobRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != ExportJobStatus.PROCESSING) {
            return;
        }
        executeClaimedJob(job);
    }

    @Transactional
    public void processQueuedJob(UUID jobId) {
        ExportJobEntity job = exportJobRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != ExportJobStatus.QUEUED) {
            return;
        }
        Instant now = Instant.now();
        job.setStatus(ExportJobStatus.PROCESSING);
        job.setStartedAt(now);
        job.setUpdatedAt(now);
        exportJobRepository.saveAndFlush(job);
        executeClaimedJob(job);
    }

    private void executeClaimedJob(ExportJobEntity job) {
        UUID jobId = job.getId();

        try {
            AuthenticatedPrincipal reconstructed = reconstructPrincipal(job);
            ReportFilter filter = deserializeFilter(job.getFiltersJson());
            ScopeContext scope = tenantAccessService.resolveCrmScope(
                    reconstructed, Capability.REPORTS_READ, filter.employeeUserId());
            OrganizationEntity org = tenantAccessService.loadActiveOrg(job.getOrganizationId());

            GeneratedPayload payload = buildArtifact(
                    reconstructed, org, scope, job.getExportType(), job.getFormat(), filter);
            if (payload.rowCount() > MAX_EXPORT_ROWS) {
                throw new IllegalStateException("Row count exceeded hard limit");
            }

            String objectKey = "exports/" + org.getId() + "/" + job.getId() + "." + job.getFormat().getExtension();
            storagePort.putObject(objectKey, payload.bytes(), job.getFormat().getContentType());

            Instant doneAt = Instant.now();
            job.setStatus(ExportJobStatus.COMPLETED);
            job.setRowCount(payload.rowCount());
            job.setFileName(payload.fileName());
            job.setContentType(job.getFormat().getContentType());
            job.setStorageObjectKey(objectKey);
            job.setCompletedAt(doneAt);
            job.setExpiresAt(doneAt.plus(ARTIFACT_TTL));
            job.setUpdatedAt(doneAt);
            exportJobRepository.save(job);

            auditService.record(
                    org.getId(),
                    job.getRequestedByUserId(),
                    null,
                    "EXPORT_JOB_COMPLETED",
                    "ExportJob",
                    job.getId().toString(),
                    Map.of("rows", payload.rowCount(), "format", job.getFormat().name()),
                    null);
        } catch (Exception ex) {
            log.error("Export job failed jobId={}", jobId, ex);
            Instant failAt = Instant.now();
            job.setStatus(ExportJobStatus.FAILED);
            job.setErrorCategory("EXPORT_GENERATION_FAILED");
            job.setErrorMessage("Unable to generate export artifact safely");
            job.setCompletedAt(failAt);
            job.setUpdatedAt(failAt);
            exportJobRepository.save(job);
        }
    }

    @Transactional
    public void expireStaleCompletedJobs() {
        Instant now = Instant.now();
        List<ExportJobEntity> stale =
                exportJobRepository.findByStatusAndExpiresAtBefore(ExportJobStatus.COMPLETED, now);
        for (ExportJobEntity job : stale) {
            markExpiredInternal(job, now);
        }
    }

    private void markExpiredInternal(ExportJobEntity job, Instant now) {
        try {
            storagePort.deleteObject(job.getStorageObjectKey());
        } catch (RuntimeException ex) {
            log.warn(
                    "Best-effort expired artifact deletion failed jobId={} key={}",
                    job.getId(),
                    job.getStorageObjectKey(),
                    ex);
        }
        job.setStatus(ExportJobStatus.EXPIRED);
        job.setDownloadTokenHash(null);
        job.setUpdatedAt(now);
        exportJobRepository.save(job);
    }

    private int estimateRowCount(
            AuthenticatedPrincipal principal,
            OrganizationEntity org,
            ScopeContext scope,
            ExportType type,
            ReportFilter filter) {
        if (type == ExportType.SUMMARY_REPORT) {
            return reportsService.getSummaryReport(principal, filter).employeeSummaries().size() + 1;
        }
        return reportsService.loadExportableReportCalls(org, scope, filter).size();
    }

    private GeneratedPayload buildArtifact(
            AuthenticatedPrincipal principal,
            OrganizationEntity org,
            ScopeContext scope,
            ExportType type,
            ExportFormat format,
            ReportFilter filter) {
        if (type == ExportType.SUMMARY_REPORT) {
            SummaryReportResponse summary = reportsService.getSummaryReport(principal, filter);
            List<String> headers = List.of(
                    "Employee",
                    "Total Calls",
                    "Connected Calls",
                    "Avg Connected (s)",
                    "Never Attended",
                    "Not Picked Up",
                    "Unique Clients",
                    "Working Hours Calls",
                    "Non-Working Calls",
                    "Total Duration (s)");
            List<List<String>> rows = new ArrayList<>();
            for (EmployeeSummaryRow row : summary.employeeSummaries()) {
                rows.add(List.of(
                        row.employeeName(),
                        String.valueOf(row.totalCalls()),
                        String.valueOf(row.connectedCalls()),
                        String.valueOf(row.avgConnectedDurationSeconds()),
                        String.valueOf(row.neverAttendedCount()),
                        String.valueOf(row.notPickedUpByClientCount()),
                        String.valueOf(row.uniqueClients()),
                        String.valueOf(row.workingHoursCalls()),
                        String.valueOf(row.nonWorkingHoursCalls()),
                        String.valueOf(row.totalDurationSeconds())));
            }
            byte[] bytes = format == ExportFormat.XLSX
                    ? TabularExportWriter.writeXlsx("Summary Report", headers, rows)
                    : TabularExportWriter.writeCsv(headers, rows);
            return new GeneratedPayload(
                    bytes, "summary-report." + format.getExtension(), rows.size());
        }

        List<CallEventEntity> calls = reportsService.loadExportableReportCalls(org, scope, filter);
        boolean maskNumbers = tenantAccessService.shouldMaskPhone(org, principal);
        ZoneId orgZone = ZoneId.of(org.getTimezone());

        Map<UUID, UserEntity> users = userRepository
                .findAllById(calls.stream().map(CallEventEntity::getEmployeeUserId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));
        Map<UUID, DeviceEntity> devices = deviceRepository
                .findAllById(calls.stream().map(CallEventEntity::getDeviceId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(DeviceEntity::getId, d -> d));

        List<String> headers = List.of(
                "Date (" + org.getTimezone() + ")",
                "Call Type",
                "Phone Number",
                "Contact",
                "Employee",
                "Duration (s)",
                "Source",
                "Device",
                "Lead Status",
                "Deal Status");
        List<List<String>> rows = new ArrayList<>(calls.size());
        for (CallEventEntity c : calls) {
            UserEntity emp = users.get(c.getEmployeeUserId());
            DeviceEntity dev = devices.get(c.getDeviceId());
            String phone = maskNumbers
                    ? PhoneNumberUtils.maskPhoneNumber(c.getPhoneOriginal())
                    : c.getPhoneOriginal();
            rows.add(List.of(
                    TS_FMT.format(c.getEventTimestamp().atZone(orgZone)),
                    c.getCallType().name(),
                    phone,
                    c.getContactNameSnapshot() != null ? c.getContactNameSnapshot() : "",
                    emp != null ? emp.getFullName() : "",
                    c.getDurationSeconds() != null ? String.valueOf(c.getDurationSeconds()) : "0",
                    c.getSimSource() != null ? c.getSimSource() : "",
                    dev != null ? dev.getModel() : "",
                    c.getLeadStatus() != null ? c.getLeadStatus() : "",
                    c.getDealStatus() != null ? c.getDealStatus() : ""));
        }
        byte[] bytes = format == ExportFormat.XLSX
                ? TabularExportWriter.writeXlsx("Call History", headers, rows)
                : TabularExportWriter.writeCsv(headers, rows);
        return new GeneratedPayload(
                bytes, "call-history-report." + format.getExtension(), rows.size());
    }

    private ExportJobEntity loadAuthorizedJob(AuthenticatedPrincipal principal, UUID jobId) {
        if (!principal.hasCapability(Capability.EXPORTS_CREATE)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Missing exports.create permission");
        }
        ExportJobEntity job = exportJobRepository
                .findByIdAndOrganizationId(jobId, principal.activeOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "EXPORT_JOB_NOT_FOUND", "Export job not found"));

        boolean canViewAny = principal.role() == OrganizationRole.OWNER
                || principal.role() == OrganizationRole.ADMIN;
        if (!canViewAny && !job.getRequestedByUserId().equals(principal.userId())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "You do not have permission to access another user's export job");
        }
        return job;
    }

    private AuthenticatedPrincipal reconstructPrincipal(ExportJobEntity job) {
        OrganizationRole role = OrganizationRole.valueOf(job.getRequestedByRole());
        Set<UUID> managedTeamIds = readTeamIds(job.getManagedTeamIdsJson());
        return new AuthenticatedPrincipal(
                job.getRequestedByUserId(),
                null,
                null,
                job.getOrganizationId(),
                null,
                role,
                RolePermissionPolicy.capabilitiesFor(role),
                null,
                managedTeamIds);
    }

    private Set<UUID> readTeamIds(String json) {
        try {
            List<String> ids = objectMapper.readValue(json, new TypeReference<>() {});
            return ids.stream().map(UUID::fromString).collect(Collectors.toSet());
        } catch (Exception ex) {
            return Set.of();
        }
    }

    private String writeJson(Object val) {
        try {
            return objectMapper.writeValueAsString(val);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private ReportFilter deserializeFilter(String json) {
        try {
            SerializedFilter sf = objectMapper.readValue(json, SerializedFilter.class);
            return sf.toReportFilter();
        } catch (Exception ex) {
            return new ReportFilter(null, null, null, null, true);
        }
    }

    private ExportJobView toView(ExportJobEntity job, String requestedByName) {
        return new ExportJobView(
                job.getId(),
                job.getExportType(),
                job.getFormat(),
                job.getStatus(),
                job.getRowCount(),
                job.getFileName(),
                job.getRequestedByUserId(),
                requestedByName,
                job.getErrorCategory(),
                job.getErrorMessage(),
                job.getExpiresAt(),
                job.getCompletedAt(),
                job.getCreatedAt());
    }

    private record SerializedFilter(
            String fromDate,
            String toDate,
            String employeeUserId,
            String callType,
            Boolean excludeConfiguredNumbers) {
        static SerializedFilter from(ReportFilter f) {
            return new SerializedFilter(
                    f.fromDate() != null ? f.fromDate().toString() : null,
                    f.toDate() != null ? f.toDate().toString() : null,
                    f.employeeUserId() != null ? f.employeeUserId().toString() : null,
                    f.callType() != null ? f.callType().name() : null,
                    f.excludeConfiguredNumbers());
        }

        ReportFilter toReportFilter() {
            return new ReportFilter(
                    fromDate != null ? LocalDate.parse(fromDate) : null,
                    toDate != null ? LocalDate.parse(toDate) : null,
                    employeeUserId != null ? UUID.fromString(employeeUserId) : null,
                    callType != null ? com.callos.platform.calls.CallType.valueOf(callType) : null,
                    excludeConfiguredNumbers);
        }
    }

    private record GeneratedPayload(byte[] bytes, String fileName, int rowCount) {}

    public record ExportRequestCommand(
            ExportType exportType, ExportFormat format, ReportFilter filter, Boolean forceAsync) {}

    public sealed interface ExportExecutionOutcome {
        record Immediate(byte[] bytes, String fileName, String contentType)
                implements ExportExecutionOutcome {}

        record Queued(ExportJobView job) implements ExportExecutionOutcome {}
    }

    public record ExportJobView(
            UUID id,
            ExportType exportType,
            ExportFormat format,
            ExportJobStatus status,
            int rowCount,
            String fileName,
            UUID requestedByUserId,
            String requestedByName,
            String errorCategory,
            String errorMessage,
            Instant expiresAt,
            Instant completedAt,
            Instant createdAt) {}

    public record DownloadUrlView(String downloadUrl, String fileName, Instant expiresAt) {}

    public record DownloadedExportPayload(byte[] bytes, String fileName, String contentType) {}
}
