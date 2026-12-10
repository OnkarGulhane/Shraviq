package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.callos.platform.identity.EmailPort;
import com.callos.platform.recordings.AudioValidationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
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
class Phase7AiInsightsIntegrationTest {

    @TestConfiguration
    static class EmailTestConfig {
        @Bean
        @Primary
        TestInviteCaptureEmailPort phase7TestEmailPort() {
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
    void generatesValidatedAiInsightsGatedBehindHumanApprovalAndPurgesOnDelete() throws Exception {
        String ownerToken = registerAndCreateOrg(
                "p7-owner-" + UUID.randomUUID() + "@example.com", "Owner P7", "Shraviq Insights Org");
        String emp1Token = inviteAndAccept(
                ownerToken, "p7-emp1-" + UUID.randomUUID() + "@example.com", "Rep One", "EMPLOYEE");
        String emp2Token = inviteAndAccept(
                ownerToken, "p7-emp2-" + UUID.randomUUID() + "@example.com", "Rep Two", "EMPLOYEE");

        UUID emp1UserId = UUID.fromString(getMe(emp1Token).get("userId").asText());
        String devToken = pairDevice(createPairingTokenFor(ownerToken, emp1UserId), "dev-p7-1", "Pixel 9");
        UUID callEventId = syncCallAndGetId(devToken, "9876500011");

        byte[] validWav = new byte[] {
            'R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'A', 'V', 'E', 'f', 'm', 't', ' '
        };
        String wavSha = AudioValidationService.computeSha256Hex(validWav);

        MvcResult sessionRes = mockMvc.perform(post("/api/v1/recordings/upload-session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "callEventId", callEventId.toString(),
                                "sourceType", "USER_UPLOAD",
                                "consentAttested", true,
                                "filename", "discovery-call.wav",
                                "contentType", "audio/wav",
                                "sizeBytes", validWav.length,
                                "durationSeconds", 15,
                                "checksumSha256", wavSha))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode sessionJson = objectMapper.readTree(sessionRes.getResponse().getContentAsString());
        String recId = sessionJson.get("recording").get("id").asText();

        mockMvc.perform(put(sessionJson.get("uploadUrl").asText())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(validWav))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/recordings/" + recId + "/complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("uploadToken", sessionJson.get("uploadToken").asText()))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/recordings/" + recId + "/transcription-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("languageCode", "en"))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/transcription-jobs/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isNoContent());

        // 1. ASEC-006: Zero autonomous CRM follow-ups created after AI extraction
        mockMvc.perform(get("/api/v1/follow-ups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // 2. AI-009: Verbatim transcript remains strictly untouched and non-AI labeled
        mockMvc.perform(get("/api/v1/recordings/" + recId + "/transcript")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiGenerated").value(false))
                .andExpect(jsonPath("$.contentLabel").value("VERBATIM_TRANSCRIPT"));

        // 3. Recording summary now surfaces aiScore and aiInsightStatus
        mockMvc.perform(get("/api/v1/recordings/" + recId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transcriptAvailable").value(true))
                .andExpect(jsonPath("$.aiScore").value(88))
                .andExpect(jsonPath("$.aiInsightStatus").value("COMPLETED"));

        // 4. AI-010..014 & ASEC-004: Structured AI insights endpoint exposes metadata & label
        mockMvc.perform(get("/api/v1/recordings/" + recId + "/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.validationPassed").value(true))
                .andExpect(jsonPath("$.aiGenerated").value(true))
                .andExpect(jsonPath("$.contentLabel").value("AI_GENERATED_INTERPRETATION"))
                .andExpect(jsonPath("$.score").value(88))
                .andExpect(jsonPath("$.promptTemplateVersion").value("callos-insights-v1"))
                .andExpect(jsonPath("$.schemaVersion").value("1.0"))
                .andExpect(jsonPath("$.keyTopics.length()").value(3))
                .andExpect(jsonPath("$.suggestedNextSteps[0]")
                        .value("Send tailored pricing breakdown and proposal summary to contact"));

        // 5. Cross-employee RBAC isolation
        mockMvc.perform(get("/api/v1/recordings/" + recId + "/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp2Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/recordings/" + recId + "/insights/flag")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("flagged", true, "reason", "Test"))))
                .andExpect(status().isForbidden());

        // 6. AI-012: Flag inaccuracy & verify persisted state
        mockMvc.perform(post("/api/v1/recordings/" + recId + "/insights/flag")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("flagged", true, "reason", "Customer asked about quarterly billing"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flaggedInaccurate").value(true))
                .andExpect(jsonPath("$.flagReason").value("Customer asked about quarterly billing"));

        // 7. ASEC-006: Explicit human approval creates CRM Follow-up
        Instant dueAt = Instant.now().plusSeconds(86400);
        mockMvc.perform(post("/api/v1/recordings/" + recId + "/insights/apply-follow-up")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "suggestionIndex", 0,
                                "dueAt", dueAt.toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.callEventId").value(callEventId.toString()))
                .andExpect(jsonPath("$.title")
                        .value("Send tailored pricing breakdown and proposal summary to contact"));

        mockMvc.perform(get("/api/v1/follow-ups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // 8. Manual regenerate clears previous flag and remains schema-validated
        mockMvc.perform(post("/api/v1/recordings/" + recId + "/insights/generate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.flaggedInaccurate").value(false));

        // 9. AI-015: Admin deletion cleanly cascades through call_ai_insights -> transcripts -> storage
        mockMvc.perform(delete("/api/v1/recordings/" + recId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("reason", "Retention cleanup"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/recordings/" + recId + "/insights")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AI_INSIGHTS_NOT_FOUND"));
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
