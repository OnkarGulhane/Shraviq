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
import com.callos.platform.integrations.WebhookHttpClientPort;
import com.callos.platform.integrations.WebhookSignatureService;
import com.callos.platform.recordings.AudioValidationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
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
class Phase8IntegrationsAndWebhooksIntegrationTest {

    @TestConfiguration
    static class IntegrationsTestConfig {
        @Bean
        @Primary
        TestInviteCaptureEmailPort phase8TestEmailPort() {
            return new TestInviteCaptureEmailPort();
        }

        @Bean
        @Primary
        RecordingWebhookHttpStub phase8WebhookHttpStub() {
            return new RecordingWebhookHttpStub();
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

    record CapturedWebhookRequest(String url, Map<String, String> headers, String body) {}

    static class RecordingWebhookHttpStub implements WebhookHttpClientPort {
        final List<CapturedWebhookRequest> requests = new CopyOnWriteArrayList<>();
        final AtomicReference<HttpDeliveryResult> nextResult = new AtomicReference<>(
                new HttpDeliveryResult(true, 200, 18, "DELIVERED", false, "Delivered HTTP 200"));

        @Override
        public HttpDeliveryResult postJson(String endpointUrl, Map<String, String> headers, String jsonBody) {
            requests.add(new CapturedWebhookRequest(endpointUrl, Map.copyOf(headers), jsonBody));
            return nextResult.get();
        }

        void reset() {
            requests.clear();
            nextResult.set(new HttpDeliveryResult(true, 200, 18, "DELIVERED", false, "Delivered HTTP 200"));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestInviteCaptureEmailPort emailPort;

    @Autowired
    private RecordingWebhookHttpStub webhookHttpStub;

    @Autowired
    private WebhookSignatureService signatureService;

    @BeforeEach
    void setUp() {
        emailPort.clear();
        webhookHttpStub.reset();
    }

    @Test
    void enforcesRbacSsrfSecretMaskingSignedR02DeliveryRetryAndManualReplay() throws Exception {
        String ownerToken = registerAndCreateOrg(
                "p8-owner-" + UUID.randomUUID() + "@example.com", "Owner P8", "Shraviq Integrations Org");
        String empToken = inviteAndAccept(
                ownerToken, "p8-emp-" + UUID.randomUUID() + "@example.com", "Sales Rep", "EMPLOYEE");
        UUID empUserId = UUID.fromString(getMe(empToken).get("userId").asText());

        // 1. Employee cannot view or configure integrations (403 Forbidden)
        mockMvc.perform(get("/api/v1/integrations/catalog")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/integrations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Blocked",
                                "connectorType", "CUSTOM_WEBHOOK",
                                "endpointUrl", "https://hooks.example.com/blocked",
                                "subscribedEvents", List.of("call.created")))))
                .andExpect(status().isForbidden());

        // 2. Catalog surfaces Zoho Flow (TBD-016), automation templates, and 6 canonical R-02 events
        mockMvc.perform(get("/api/v1/integrations/catalog")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.catalog.length()").value(8))
                .andExpect(jsonPath("$.supportedEvents.length()").value(6))
                .andExpect(jsonPath("$.health.activeConnections").value(0));

        // 3. SSRF protection blocks http://, 127.0.0.1, and 169.254.169.254 metadata targets
        for (String unsafeUrl : List.of(
                "http://hooks.example.com/plain",
                "https://127.0.0.1/internal",
                "https://169.254.169.254/latest/meta-data/")) {
            mockMvc.perform(post("/api/v1/integrations")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "name", "Unsafe Webhook",
                                    "connectorType", "CUSTOM_WEBHOOK",
                                    "endpointUrl", unsafeUrl,
                                    "subscribedEvents", List.of("call.created")))))
                    .andExpect(status().isBadRequest());
        }

        // 4. Create Zoho CRM Flow integration -> returns plaintext signingSecret ONCE, masks on reads
        MvcResult createRes = mockMvc.perform(post("/api/v1/integrations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Zoho Flow Primary",
                                "connectorType", "ZOHO_CRM_FLOW",
                                "endpointUrl", "https://hooks.zoho.example.com/flow/trigger",
                                "subscribedEvents", List.of(
                                        "call.created",
                                        "call.updated",
                                        "lead.status_changed",
                                        "followup.created",
                                        "opportunity.status_changed",
                                        "transcript.completed"),
                                "authHeaderName", "X-Zoho-Flow-Key",
                                "authToken", "zoho_tok_987654",
                                "config", Map.of("module", "Leads")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.signingSecret").isNotEmpty())
                .andExpect(jsonPath("$.integration.status").value("ACTIVE"))
                .andExpect(jsonPath("$.integration.authTokenMasked").value("••••7654"))
                .andReturn();
        JsonNode createJson = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String integrationId = createJson.get("integration").get("id").asText();
        String signingSecret = createJson.get("signingSecret").asText();
        assertThat(signingSecret).startsWith("whsec_");

        MvcResult listRes = mockMvc.perform(get("/api/v1/integrations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(listRes.getResponse().getContentAsString()).doesNotContain(signingSecret);
        assertThat(listRes.getResponse().getContentAsString()).doesNotContain("zoho_tok_987654");

        // 5. Test connection sends signed Zoho Flow probe and succeeds
        mockMvc.perform(post("/api/v1/integrations/" + integrationId + "/test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.responseCategory").value("DELIVERED"));

        assertThat(webhookHttpStub.requests).hasSize(1);
        CapturedWebhookRequest probeReq = webhookHttpStub.requests.getFirst();
        assertThat(probeReq.headers().get("X-Zoho-Flow-Key")).isEqualTo("zoho_tok_987654");
        assertThat(probeReq.headers().get("X-CallOS-Event-Type")).isEqualTo("integration.test");
        assertThat(probeReq.body()).contains("\"zohoFlowSource\":\"callos_platform\"");
        assertThat(signatureService.verify(
                        signingSecret,
                        probeReq.headers().get("X-CallOS-Signature"),
                        probeReq.body(),
                        Instant.now(),
                        300))
                .isTrue();

        // 6. Rotate signing secret -> new secret issued once
        MvcResult rotateRes = mockMvc.perform(post("/api/v1/integrations/" + integrationId + "/rotate-secret")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signingSecret").isNotEmpty())
                .andReturn();
        String rotatedSecret = objectMapper.readTree(rotateRes.getResponse().getContentAsString())
                .get("signingSecret").asText();
        assertThat(rotatedSecret).isNotEqualTo(signingSecret);

        webhookHttpStub.reset();

        // 7. Trigger all 6 R-02 business events cleanly across domain APIs
        String devToken = pairDevice(createPairingTokenFor(ownerToken, empUserId), "dev-p8-1", "Pixel 9");
        UUID callEventId = syncCallAndGetId(devToken, "9876508888"); // call.created

        MvcResult contactRes = mockMvc.perform(post("/api/v1/contacts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Asha Mehta",
                                "primaryPhone", "9876508888",
                                "leadStatus", "New",
                                "linkCallEventId", callEventId.toString())))) // call.updated
                .andExpect(status().isCreated())
                .andReturn();
        String contactId = objectMapper.readTree(contactRes.getResponse().getContentAsString())
                .get("id").asText();

        mockMvc.perform(patch("/api/v1/contacts/" + contactId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("leadStatus", "Qualified"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leadStatus").value("QUALIFIED"));

        mockMvc.perform(post("/api/v1/follow-ups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contactId", contactId,
                                "callEventId", callEventId.toString(),
                                "title", "Send Zoho deck",
                                "dueAt", Instant.now().plusSeconds(7200).toString())))) // followup.created
                .andExpect(status().isCreated());

        MvcResult dealRes = mockMvc.perform(post("/api/v1/opportunities")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contactId", contactId,
                                "title", "Annual CRM Suite",
                                "amount", "50000")))) // opportunity.status_changed
                .andExpect(status().isCreated())
                .andReturn();
        assertThat(objectMapper.readTree(dealRes.getResponse().getContentAsString()).get("status").asText())
                .isEqualTo("OPEN");

        byte[] validWav = new byte[] {
            'R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'A', 'V', 'E', 'f', 'm', 't', ' '
        };
        MvcResult uploadSession = mockMvc.perform(post("/api/v1/recordings/upload-session")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "callEventId", callEventId.toString(),
                                "sourceType", "USER_UPLOAD",
                                "consentAttested", true,
                                "filename", "p8-call.wav",
                                "contentType", "audio/wav",
                                "sizeBytes", validWav.length,
                                "durationSeconds", 15,
                                "checksumSha256", AudioValidationService.computeSha256Hex(validWav)))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode uploadJson = objectMapper.readTree(uploadSession.getResponse().getContentAsString());
        String recId = uploadJson.get("recording").get("id").asText();
        mockMvc.perform(put(uploadJson.get("uploadUrl").asText())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(validWav))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/recordings/" + recId + "/complete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("uploadToken", uploadJson.get("uploadToken").asText()))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/recordings/" + recId + "/transcription-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("languageCode", "en"))))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/transcription-jobs/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken))
                .andExpect(status().isNoContent()); // transcript.completed

        // Process queued webhook deliveries
        mockMvc.perform(post("/api/v1/integrations/deliveries/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        List<String> deliveredTypes = webhookHttpStub.requests.stream()
                .map(r -> r.headers().get("X-CallOS-Event-Type"))
                .toList();
        assertThat(deliveredTypes).contains(
                "call.created",
                "call.updated",
                "lead.status_changed",
                "followup.created",
                "opportunity.status_changed",
                "transcript.completed");

        // All outbound requests must verify against rotatedSecret cleanly
        for (CapturedWebhookRequest req : webhookHttpStub.requests) {
            assertThat(signatureService.verify(
                            rotatedSecret,
                            req.headers().get("X-CallOS-Signature"),
                            req.body(),
                            Instant.now(),
                            300))
                    .isTrue();
        }

        // 8. Simulate HTTP 422 failure -> FAILED, inspect history, replay -> DELIVERED
        webhookHttpStub.nextResult.set(new WebhookHttpClientPort.HttpDeliveryResult(
                false, 422, 22, "HTTP_4XX", false, "Receiver rejected webhook payload (HTTP 422)"));

        mockMvc.perform(post("/api/v1/follow-ups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contactId", contactId,
                                "title", "Replay Failure Case",
                                "dueAt", Instant.now().plusSeconds(10800).toString()))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/integrations/deliveries/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        MvcResult failedDeliveriesRes = mockMvc.perform(get("/api/v1/integrations/deliveries")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("status", "FAILED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andReturn();
        String failedDeliveryId = objectMapper.readTree(failedDeliveriesRes.getResponse().getContentAsString())
                .get("items").get(0).get("id").asText();

        webhookHttpStub.nextResult.set(new WebhookHttpClientPort.HttpDeliveryResult(
                true, 200, 15, "DELIVERED", false, "Delivered HTTP 200"));

        MvcResult replayRes = mockMvc.perform(post("/api/v1/integrations/deliveries/" + failedDeliveryId + "/replay")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.replayedFromDeliveryId").value(failedDeliveryId))
                .andReturn();
        String replayedId = objectMapper.readTree(replayRes.getResponse().getContentAsString())
                .get("id").asText();

        mockMvc.perform(post("/api/v1/integrations/deliveries/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/integrations/deliveries/" + replayedId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.delivery.status").value("DELIVERED"))
                .andExpect(jsonPath("$.attempts.length()").value(1))
                .andExpect(jsonPath("$.attempts[0].replay").value(true));

        // 9. Pause, resume, check health counters, and disconnect
        mockMvc.perform(post("/api/v1/integrations/" + integrationId + "/pause")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"));

        mockMvc.perform(post("/api/v1/integrations/" + integrationId + "/resume")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(get("/api/v1/integrations/catalog")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.health.activeConnections").value(1))
                .andExpect(jsonPath("$.health.failedLast24h").value(1))
                .andExpect(jsonPath("$.health.inQueueCount").value(0));

        mockMvc.perform(delete("/api/v1/integrations/" + integrationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNoContent());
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
