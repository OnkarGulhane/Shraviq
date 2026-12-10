package com.callos.platform.exports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.AppProperties;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.reports.ReportsService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TokenCryptoService;
import com.callos.platform.storage.StoragePort;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ExportServiceTest {

    private final ExportJobRepository jobRepo = mock(ExportJobRepository.class);
    private final ReportsService reportsService = mock(ReportsService.class);
    private final MembershipRepository membershipRepo = mock(MembershipRepository.class);
    private final OrganizationRepository orgRepo = mock(OrganizationRepository.class);
    private final TenantAccessService accessService =
            new TenantAccessService(membershipRepo, orgRepo);
    private final UserRepository userRepo = mock(UserRepository.class);
    private final DeviceRepository deviceRepo = mock(DeviceRepository.class);
    private final StoragePort storagePort = mock(StoragePort.class);
    private final TokenCryptoService tokenCrypto = new TokenCryptoService(new AppProperties(
            "callos",
            "test",
            "api",
            "0.1.0",
            "v1",
            "http://localhost:3000",
            new AppProperties.CorsProperties(List.of("http://localhost:3000")),
            new AppProperties.AuthProperties(
                    "test-suite-signing-key-with-at-least-32-chars",
                    900, 604800, "callos_refresh", false, 1800, 604800),
            AppProperties.EmailProperties.defaults()));
    private final AuditService auditService = mock(AuditService.class);

    private final ExportService service = new ExportService(
            jobRepo,
            reportsService,
            accessService,
            userRepo,
            deviceRepo,
            storagePort,
            tokenCrypto,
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
    void enforcesOwnershipAndTokenValidityOnPrivateArtifactDownload() {
        UUID orgId = UUID.randomUUID();
        UUID ownerReqId = UUID.randomUUID();
        UUID otherEmpId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();

        ExportJobEntity job = new ExportJobEntity(
                jobId, orgId, ownerReqId, "EMPLOYEE", "[]",
                ExportType.CALL_HISTORY_REPORT, ExportFormat.XLSX, "{}",
                ExportJobStatus.COMPLETED, Instant.now(), Instant.now());
        job.setStorageObjectKey("exports/org/file.xlsx");
        job.setFileName("call-history-report.xlsx");
        job.setContentType(ExportFormat.XLSX.getContentType());
        job.setDownloadTokenHash(tokenCrypto.sha256Hex("valid-secret-token"));
        job.setExpiresAt(Instant.now().plusSeconds(3600));

        when(jobRepo.findByIdAndOrganizationId(jobId, orgId)).thenReturn(Optional.of(job));

        assertThatThrownBy(() -> service.downloadArtifact(
                principal(otherEmpId, orgId, OrganizationRole.EMPLOYEE), jobId, "valid-secret-token"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> service.downloadArtifact(
                principal(ownerReqId, orgId, OrganizationRole.EMPLOYEE), jobId, "wrong-token"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("INVALID_DOWNLOAD_TOKEN"));
    }

    @Test
    void marksExpiredExportArtifactAndBlocksDownload() {
        UUID orgId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();

        ExportJobEntity expired = new ExportJobEntity(
                jobId, orgId, empId, "EMPLOYEE", "[]",
                ExportType.SUMMARY_REPORT, ExportFormat.CSV, "{}",
                ExportJobStatus.COMPLETED, Instant.now().minusSeconds(90000), Instant.now());
        expired.setExpiresAt(Instant.now().minusSeconds(60));
        when(jobRepo.findByIdAndOrganizationId(jobId, orgId)).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.issueExpiringDownloadUrl(
                principal(empId, orgId, OrganizationRole.EMPLOYEE), jobId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.GONE));
    }

    @Test
    void claimsQueuedJobsAtomicallyAndSwallowsStorageCleanupFailuresOnExpiry() {
        UUID orgId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();

        ExportJobEntity queued = new ExportJobEntity(
                jobId, orgId, empId, "EMPLOYEE", "[]",
                ExportType.CALL_HISTORY_REPORT, ExportFormat.CSV, "{}",
                ExportJobStatus.QUEUED, Instant.now().minusSeconds(10), Instant.now());
        when(jobRepo.lockNextQueuedJobs(10)).thenReturn(List.of(queued));

        List<UUID> claimed = service.claimQueuedJobIds(10);
        assertThat(claimed).containsExactly(jobId);
        assertThat(queued.getStatus()).isEqualTo(ExportJobStatus.PROCESSING);
        assertThat(queued.getStartedAt()).isNotNull();
        verify(jobRepo).saveAllAndFlush(List.of(queued));

        ExportJobEntity staleCompleted = new ExportJobEntity(
                UUID.randomUUID(), orgId, empId, "EMPLOYEE", "[]",
                ExportType.SUMMARY_REPORT, ExportFormat.XLSX, "{}",
                ExportJobStatus.COMPLETED, Instant.now().minusSeconds(90000), Instant.now());
        staleCompleted.setStorageObjectKey("exports/org/stale.xlsx");
        staleCompleted.setExpiresAt(Instant.now().minusSeconds(60));
        when(jobRepo.findByStatusAndExpiresAtBefore(any(), any())).thenReturn(List.of(staleCompleted));
        doThrow(new RuntimeException("transient r2 timeout"))
                .when(storagePort)
                .deleteObject("exports/org/stale.xlsx");

        service.expireStaleCompletedJobs();
        assertThat(staleCompleted.getStatus()).isEqualTo(ExportJobStatus.EXPIRED);
        assertThat(staleCompleted.getDownloadTokenHash()).isNull();
    }
}
