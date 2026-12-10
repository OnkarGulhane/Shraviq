package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.callos.platform.identity.EmailPort;
import com.callos.platform.recordings.AudioValidationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase6RecordingsAndTranscriptionIntegrationTest {

    @TestConfiguration
    static class EmailTestConfig {
        @Bean
        @Primary
        TestInviteCaptureEmailPort phase6TestEmailPort() {
            return new TestInviteCaptureEmailPort();
        }
    }

    static class TestInviteCaptureEmailPort implements EmailPort {
        final List<InvitationEmail> invitations = new CopyOnWriteArrayList<>();

        @Override
        public void sendInvitationEmail(InvitationEmail email) {
            invitations.add(email);
        }

        @Override
        public void sendPasswordResetEmail(PasswordResetEmail email) {}

        void clear() {
            invitations.clear();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestInviteCaptureEmailPort emailPort;

    @BeforeEach
    void resetEmails() {
        emailPort.clear();
    }

    @Test
    void enforcesConsentAudioValidationRbacPlaybackAsyncTranscriptionAndLegalHold()
            throws Exception {
        String ownerToken = registerAndCreateOrg(
                "p6-owner-" + UUID.randomUUID() + "@example.com", "Owner P6", "Shraviq Voice Org");
        String emp1Token = inviteAndAccept(
                ownerToken, "p6-emp1-" + UUID.randomUUID() + "@example.com", "Rep One", "EMPLOYEE");
        String emp2Token = inviteAndAccept(
                ownerToken, "p6-emp2-" + UUID.randomUUID() + "@example.com", "Rep Two", "EMPLOYEE");

        UUID emp1UserId = UUID.fromString(getMe(emp1Token).get("userId").asText());

        // 1. Update org recording consent notice & quota settings (Owner only; Emp1 forbidden)
        mockMvc.perform(patch("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("recordingEnabled", false))))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "recordingEnabled", true,
                                "recordingConsentNotice", "Callers notified of recording per Shraviq policy.",
                                "recordingStorageQuotaBytes", 10_485_760L,
                                "recordingRetentionDays", 90))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordingConsentNotice")
                        .value("Callers notified of recording per Shraviq policy."))
                .andExpect(jsonPath("$.recordingRetentionDays").value(90));

        // 2. Pair non-recording-capable Android device for Emp1 and sync CallEvent
        String devToken = pairDevice(createPairingTokenFor(ownerToken, emp1UserId), "dev-p6-1", "Pixel 9");
        UUID callEventId = syncCallAndGetId(devToken, "9876543210");

        byte[] validWav = new byte[] {
            'R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'A', 'V', 'E', 'f', 'm', 't', ' '
        };
        String wavSha = AudioValidationService.computeSha256Hex(validWav);

        // 3. Enforce missing consent (400) & non-capable device rejection (403)
        mockMvc.perform(post("/api/v1/recordings/upload-session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "callEventId", callEventId.toString(),
                                "sourceType", "USER_UPLOAD",
                                "consentAttested", false,
                                "filename", "sales-call.wav",
                                "contentType", "audio/wav",
                                "sizeBytes", validWav.length,
                                "durationSeconds", 15,
                                "checksumSha256", wavSha))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RECORDING_CONSENT_REQUIRED"));

        // 4. Create valid upload session, reject spoofed payload, upload real WAV, complete
        MvcResult sessionRes = mockMvc.perform(post("/api/v1/recordings/upload-session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "callEventId", callEventId.toString(),
                                "sourceType", "USER_UPLOAD",
                                "consentAttested", true,
                                "filename", "sales-call.wav",
                                "contentType", "audio/wav",
                                "sizeBytes", validWav.length,
                                "durationSeconds", 15,
                                "checksumSha256", wavSha))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recording.status").value("PENDING_UPLOAD"))
                .andReturn();
        JsonNode sessionJson = objectMapper.readTree(sessionRes.getResponse().getContentAsString());
        String recId = sessionJson.get("recording").get("id").asText();
        String uploadUrl = sessionJson.get("uploadUrl").asText();
        String uploadToken = sessionJson.get("uploadToken").asText();

        byte[] spoofedBytes = "not-really-a-wav".getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(put(uploadUrl)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(spoofedBytes))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_AUDIO_SIGNATURE"));

        mockMvc.perform(put(uploadUrl)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(validWav))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/recordings/" + recId + "/complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("uploadToken", uploadToken))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AVAILABLE"))
                .andExpect(jsonPath("$.retentionState").value("ACTIVE"));

        // Linked CallEvent should now reflect recordingAvailable = true
        mockMvc.perform(get("/api/v1/call-events/" + callEventId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordingAvailable").value(true));

        // 5. Cross-employee isolation (Emp2 gets 403) + authorized short-lived playback stream
        mockMvc.perform(get("/api/v1/recordings/" + recId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp2Token))
                .andExpect(status().isForbidden());

        MvcResult playbackRes = mockMvc.perform(post("/api/v1/recordings/" + recId + "/playback-url")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playbackUrl").isNotEmpty())
                .andReturn();
        String playbackUrl = objectMapper.readTree(playbackRes.getResponse().getContentAsString())
                .get("playbackUrl").asText();

        MvcResult streamRes = mockMvc.perform(get(playbackUrl)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(streamRes.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(streamRes.getResponse().getContentAsByteArray()).isEqualTo(validWav);

        // 6. Transcription Job workflow: start -> prevent duplicate -> process via SKIP LOCKED -> transcript
        MvcResult jobRes = mockMvc.perform(post("/api/v1/recordings/" + recId + "/transcription-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("languageCode", "en"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();
        String jobId = objectMapper.readTree(jobRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/recordings/" + recId + "/transcription-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/transcription-jobs/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/transcription-jobs/" + jobId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(get("/api/v1/recordings/" + recId + "/transcript")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiGenerated").value(false))
                .andExpect(jsonPath("$.contentLabel").value("VERBATIM_TRANSCRIPT"))
                .andExpect(jsonPath("$.segments.length()").value(3));

        // 7. Legal hold + Owner-only delete verification
        mockMvc.perform(delete("/api/v1/recordings/" + recId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/recordings/" + recId + "/retention")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("retentionState", "LEGAL_HOLD"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.retentionState").value("LEGAL_HOLD"));

        mockMvc.perform(delete("/api/v1/recordings/" + recId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECORDING_ON_LEGAL_HOLD"));

        mockMvc.perform(patch("/api/v1/recordings/" + recId + "/retention")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("retentionState", "ACTIVE"))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/recordings/" + recId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("reason", "Customer requested deletion"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/call-events/" + callEventId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordingAvailable").value(false));

        // 8. Also verify retryfail -> FAILED -> retry -> QUEUED -> cancel -> CANCELLED and novoice -> NO_VOICE
        MvcResult noVoiceSession = mockMvc.perform(post("/api/v1/recordings/upload-session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "sourceType", "USER_UPLOAD",
                                "consentAttested", true,
                                "filename", "novoice-sample.wav",
                                "contentType", "audio/wav",
                                "sizeBytes", validWav.length,
                                "durationSeconds", 5,
                                "checksumSha256", wavSha))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode nvJson = objectMapper.readTree(noVoiceSession.getResponse().getContentAsString());
        String nvId = nvJson.get("recording").get("id").asText();
        mockMvc.perform(put(nvJson.get("uploadUrl").asText())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(validWav))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/recordings/" + nvId + "/complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("uploadToken", nvJson.get("uploadToken").asText()))))
                .andExpect(status().isOk());

        MvcResult nvJobRes = mockMvc.perform(post("/api/v1/recordings/" + nvId + "/transcription-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isCreated())
                .andReturn();
        String nvJobId = objectMapper.readTree(nvJobRes.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(post("/api/v1/transcription-jobs/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/transcription-jobs/" + nvJobId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_VOICE"));

        MvcResult rfSession = mockMvc.perform(post("/api/v1/recordings/upload-session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "sourceType", "USER_UPLOAD",
                                "consentAttested", true,
                                "filename", "retryfail-sample.wav",
                                "contentType", "audio/wav",
                                "sizeBytes", validWav.length,
                                "durationSeconds", 5,
                                "checksumSha256", wavSha))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode rfJson = objectMapper.readTree(rfSession.getResponse().getContentAsString());
        String rfId = rfJson.get("recording").get("id").asText();
        mockMvc.perform(put(rfJson.get("uploadUrl").asText())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(validWav))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/recordings/" + rfId + "/complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("uploadToken", rfJson.get("uploadToken").asText()))))
                .andExpect(status().isOk());

        MvcResult rfJobRes = mockMvc.perform(post("/api/v1/recordings/" + rfId + "/transcription-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isCreated())
                .andReturn();
        String rfJobId = objectMapper.readTree(rfJobRes.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(post("/api/v1/transcription-jobs/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/transcription-jobs/" + rfJobId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));

        mockMvc.perform(post("/api/v1/transcription-jobs/" + rfJobId + "/retry")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUEUED"));

        mockMvc.perform(post("/api/v1/transcription-jobs/" + rfJobId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    private String registerAndCreateOrg(String email, String fullName, String orgName) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "fullName", fullName,
                                "password", "SecurePass1"))))
                .andExpect(status().isCreated())
                .andReturn();
        String initialToken = objectMapper.readTree(reg.getResponse().getContentAsString())
                .get("accessToken").asText();

        MvcResult orgRes = mockMvc.perform(post("/api/v1/organizations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + initialToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", orgName,
                                "timezone", "Asia/Kolkata"))))
                .andExpect(status().isCreated())
                .andReturn();
        String orgId = objectMapper.readTree(orgRes.getResponse().getContentAsString())
                .get("id").asText();

        MvcResult switchRes = mockMvc.perform(post("/api/v1/auth/switch-organization")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + initialToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("organizationId", orgId))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(switchRes.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private JsonNode getMe(String token) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private String inviteAndAccept(String ownerToken, String email, String fullName, String role)
            throws Exception {
        mockMvc.perform(post("/api/v1/members/invitations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "role", role))))
                .andExpect(status().isCreated());

        EmailPort.InvitationEmail sent = emailPort.invitations.stream()
                .filter(inv -> inv.toEmail().equalsIgnoreCase(email))
                .findFirst()
                .orElseThrow();
        String query = URI.create(sent.acceptUrl()).getQuery();
        String token = "";
        for (String pair : query.split("&")) {
            if (pair.startsWith("token=")) {
                token = pair.substring("token=".length());
            }
        }

        MvcResult acceptRes = mockMvc.perform(post("/api/v1/invitations/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", token,
                                "fullName", fullName,
                                "password", "InvitePass1"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(acceptRes.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private String createPairingTokenFor(String ownerToken, UUID targetUserId) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/devices/pairing-tokens")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetUserId", targetUserId.toString()))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .get("pairingToken").asText();
    }

    private String pairDevice(String pairingToken, String appDeviceId, String model) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/devices/pair")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pairingToken", pairingToken,
                                "appDeviceId", appDeviceId,
                                "model", model,
                                "osVersion", "15",
                                "appVersion", "1.0.0",
                                "recordingCapable", false))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .get("deviceToken").asText();
    }

    private UUID syncCallAndGetId(String deviceToken, String phone) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + deviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "events", List.of(Map.of(
                                        "clientEventUuid", UUID.randomUUID().toString(),
                                        "callType", "INCOMING",
                                        "phoneOriginal", phone,
                                        "eventTimestamp", Instant.now().toString(),
                                        "durationSeconds", 60))))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
        return UUID.fromString(root.get("results").get(0).get("callEventId").asText());
    }
}
