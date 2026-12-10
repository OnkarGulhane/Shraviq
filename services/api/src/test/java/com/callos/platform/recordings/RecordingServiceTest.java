package com.callos.platform.recordings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.ai.CallAiInsightRepository;
import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.config.AppProperties;
import com.callos.platform.config.RecordingProperties;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TokenCryptoService;
import com.callos.platform.storage.StoragePort;
import com.callos.platform.transcription.TranscriptRepository;
import com.callos.platform.transcription.TranscriptionJobRepository;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class RecordingServiceTest {

    private final RecordingRepository recordingRepo = mock(RecordingRepository.class);
    private final CallEventRepository callRepo = mock(CallEventRepository.class);
    private final DeviceRepository deviceRepo = mock(DeviceRepository.class);
    private final UserRepository userRepo = mock(UserRepository.class);
    private final TranscriptionJobRepository jobRepo = mock(TranscriptionJobRepository.class);
    private final TranscriptRepository transcriptRepo = mock(TranscriptRepository.class);
    private final CallAiInsightRepository insightRepo = mock(CallAiInsightRepository.class);
    private final MembershipRepository membershipRepo = mock(MembershipRepository.class);
    private final OrganizationRepository orgRepo = mock(OrganizationRepository.class);
    private final TenantAccessService accessService = new TenantAccessService(membershipRepo, orgRepo);
    private final AudioValidationService validator = new AudioValidationService();
    private final StoragePort storagePort = mock(StoragePort.class);
    private final TokenCryptoService tokenCrypto = new TokenCryptoService(new AppProperties(
            "callos", "test", "api", "0.1.0", "v1", "http://localhost:3000",
            new AppProperties.CorsProperties(List.of("http://localhost:3000")),
            new AppProperties.AuthProperties(
                    "test-suite-signing-key-with-at-least-32-chars",
                    900, 604800, "callos_refresh", false, 1800, 604800),
            AppProperties.EmailProperties.defaults()));
    private final AuditService auditService = mock(AuditService.class);

    private final RecordingService service = new RecordingService(
            recordingRepo, callRepo, deviceRepo, userRepo, jobRepo, transcriptRepo, insightRepo,
            accessService, validator, storagePort, tokenCrypto, auditService,
            RecordingProperties.defaults());

    private OrganizationEntity activeOrg(UUID orgId) {
        return new OrganizationEntity(
                orgId, "ORG-REC1", "Rec Org", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE",
                Instant.now(), Instant.now());
    }

    private AuthenticatedPrincipal principal(UUID userId, UUID orgId, OrganizationRole role) {
        return new AuthenticatedPrincipal(
                userId, "user@example.com", "Rep One", orgId, UUID.randomUUID(),
                role, RolePermissionPolicy.capabilitiesFor(role), null, Set.of());
    }

    @Test
    void enforcesConsentPolicyQuotaAndDeviceRecordingCapabilityOnUploadSession() {
        UUID orgId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();
        UUID deviceId = UUID.randomUUID();
        OrganizationEntity org = activeOrg(orgId);
        org.setRecordingStorageQuotaBytes(1024L);
        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org));
        when(recordingRepo.sumAllocatedBytesByOrganization(orgId)).thenReturn(900L);

        String wavSha = AudioValidationService.computeSha256Hex(AudioValidationServiceTest.sampleWavBytes());
        AuthenticatedPrincipal emp = principal(empId, orgId, OrganizationRole.EMPLOYEE);

        // Missing consent rejected
        assertThatThrownBy(() -> service.createUploadSession(
                emp,
                new RecordingService.CreateUploadSessionCommand(
                        null, empId, RecordingSourceType.USER_UPLOAD, null,
                        false, "call.wav", "audio/wav", 100, 12, wavSha),
                "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("RECORDING_CONSENT_REQUIRED"));

        // Quota exceeded rejected
        assertThatThrownBy(() -> service.createUploadSession(
                emp,
                new RecordingService.CreateUploadSessionCommand(
                        null, empId, RecordingSourceType.USER_UPLOAD, null,
                        true, "call.wav", "audio/wav", 200, 12, wavSha),
                "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("RECORDING_QUOTA_EXCEEDED"));

        // Non-capable device blocked for AUTHORIZED_DEVICE_SYNC
        org.setRecordingStorageQuotaBytes(10_000_000L);
        DeviceEntity nonCapable = new DeviceEntity(
                deviceId, orgId, empId, "dev-1", "Pixel", "14", "1.0",
                false, "Unsupported OS", "ACTIVE", Instant.now(), Instant.now());
        when(deviceRepo.findByIdAndOrganizationId(deviceId, orgId)).thenReturn(Optional.of(nonCapable));

        assertThatThrownBy(() -> service.createUploadSession(
                emp,
                new RecordingService.CreateUploadSessionCommand(
                        null, empId, RecordingSourceType.AUTHORIZED_DEVICE_SYNC, deviceId,
                        true, "call.wav", "audio/wav", 16, 12, wavSha),
                "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("DEVICE_RECORDING_NOT_AUTHORIZED"));
    }

    @Test
    void protectsLegalHoldDeletionAndPurgesStorageWhenReleased() {
        UUID orgId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID recId = UUID.randomUUID();

        RecordingEntity entity = new RecordingEntity(
                recId, orgId, null, ownerId, ownerId,
                RecordingSourceType.USER_UPLOAD, null, true, "Notice",
                RecordingStatus.AVAILABLE, "call.wav", "audio/wav", 16, 10,
                "a".repeat(64), "recordings/" + orgId + "/" + recId + ".wav",
                null, null, RetentionState.LEGAL_HOLD, Instant.now(), Instant.now());
        when(recordingRepo.findByIdAndOrganizationId(recId, orgId)).thenReturn(Optional.of(entity));

        AuthenticatedPrincipal admin = principal(UUID.randomUUID(), orgId, OrganizationRole.ADMIN);

        assertThatThrownBy(() -> service.deleteRecording(admin, recId, "Cleanup", "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("RECORDING_ON_LEGAL_HOLD");
                });

        entity.setRetentionState(RetentionState.ACTIVE);
        service.deleteRecording(admin, recId, "Retention elapsed", "127.0.0.1");

        assertThat(entity.getStatus()).isEqualTo(RecordingStatus.DELETED);
        assertThat(entity.getRetentionState()).isEqualTo(RetentionState.PURGED);
        verify(storagePort).deleteObject("recordings/" + orgId + "/" + recId + ".wav");
        verify(insightRepo).deleteByOrganizationIdAndRecordingId(orgId, recId);
        verify(transcriptRepo).deleteByOrganizationIdAndRecordingId(orgId, recId);
    }
}
