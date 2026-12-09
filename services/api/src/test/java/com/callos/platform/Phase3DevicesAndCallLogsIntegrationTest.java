package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.callos.platform.identity.EmailPort;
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
class Phase3DevicesAndCallLogsIntegrationTest {

    @TestConfiguration
    static class EmailTestConfig {
        @Bean
        @Primary
        TestInviteCaptureEmailPort phase3TestEmailPort() {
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
    void enforcesDevicePairingIdempotentSyncMaskingRbacCrossTenantIsolationAndRevocation()
            throws Exception {
        // 1. Setup Org A with Owner A, Teams 1 & 2, Manager (Team 1), Emp1 (Team 1), Emp2 (Team 2), Billing
        String ownerAToken = registerAndCreateOrg(
                "p3-ownera-" + UUID.randomUUID() + "@example.com", "Owner A", "CallOS Sales Alpha");
        UUID orgAId = UUID.fromString(getMe(ownerAToken).get("activeOrganizationId").asText());

        String team1Id = createTeam(ownerAToken, "Team One");
        String team2Id = createTeam(ownerAToken, "Team Two");

        String mgrEmail = "p3-mgr-" + UUID.randomUUID() + "@example.com";
        String emp1Email = "p3-emp1-" + UUID.randomUUID() + "@example.com";
        String emp2Email = "p3-emp2-" + UUID.randomUUID() + "@example.com";
        String billEmail = "p3-bill-" + UUID.randomUUID() + "@example.com";

        String mgrTokenInitial = inviteAndAccept(ownerAToken, mgrEmail, "Manager One", "MANAGER", team1Id);
        String emp1Token = inviteAndAccept(ownerAToken, emp1Email, "Employee One", "EMPLOYEE", team1Id);
        String emp2Token = inviteAndAccept(ownerAToken, emp2Email, "Employee Two", "EMPLOYEE", team2Id);
        String billingToken = inviteAndAccept(ownerAToken, billEmail, "Billing User", "BILLING_USER", null);

        UUID mgrMembershipId = findMembershipIdByEmail(ownerAToken, mgrEmail);
        UUID emp2MembershipId = findMembershipIdByEmail(ownerAToken, emp2Email);
        mockMvc.perform(patch("/api/v1/members/" + mgrMembershipId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("managedTeamIds", List.of(team1Id)))))
                .andExpect(status().isOk());

        // Refresh manager token so managedTeamIds are active
        MvcResult mgrSwitch = mockMvc.perform(post("/api/v1/auth/switch-organization")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + mgrTokenInitial)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("organizationId", orgAId.toString()))))
                .andExpect(status().isOk())
                .andReturn();
        String mgrToken = objectMapper.readTree(mgrSwitch.getResponse().getContentAsString())
                .get("accessToken").asText();

        // Setup Org B with Owner B for cross-tenant isolation tests
        String ownerBToken = registerAndCreateOrg(
                "p3-ownerb-" + UUID.randomUUID() + "@example.com", "Owner B", "CallOS Sales Beta");

        // 2. Emp1 generates self-pairing token & pairs Android device
        MvcResult pairTokRes = mockMvc.perform(post("/api/v1/devices/pairing-tokens")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pairingToken").isNotEmpty())
                .andReturn();
        String pairingCode1 = objectMapper.readTree(pairTokRes.getResponse().getContentAsString())
                .get("pairingToken").asText();

        MvcResult pairRes = mockMvc.perform(post("/api/v1/devices/pair")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pairingToken", pairingCode1,
                                "appDeviceId", "android-emp1-001",
                                "model", "Samsung Galaxy A54",
                                "osVersion", "14",
                                "appVersion", "1.0.0",
                                "recordingCapable", false,
                                "capabilityNotes", "Metadata-only (OS restriction)"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deviceToken").isNotEmpty())
                .andReturn();

        JsonNode pairJson = objectMapper.readTree(pairRes.getResponse().getContentAsString());
        String emp1DeviceId = pairJson.get("deviceId").asText();
        String emp1DeviceToken = pairJson.get("deviceToken").asText();
        assertThat(emp1DeviceToken).startsWith("dev_");

        // Single-use pairing token cannot be reused
        mockMvc.perform(post("/api/v1/devices/pair")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pairingToken", pairingCode1,
                                "appDeviceId", "android-emp1-002",
                                "model", "Pixel 8",
                                "osVersion", "14",
                                "appVersion", "1.0.0"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PAIRING_TOKEN"));

        // Owner pairs Emp2's device
        UUID emp2UserId = UUID.fromString(getMe(emp2Token).get("userId").asText());
        String emp2PairCode = createPairingTokenFor(ownerAToken, emp2UserId);
        String emp2DeviceToken = pairDevice(emp2PairCode, "android-emp2-001", "OnePlus 12");

        // 3. Emp1 syncs offline batch idempotently
        UUID call1Uuid = UUID.randomUUID();
        UUID call2Uuid = UUID.randomUUID();
        String syncBody = objectMapper.writeValueAsString(Map.of(
                "events", List.of(
                        Map.of(
                                "clientEventUuid", call1Uuid.toString(),
                                "callType", "INCOMING",
                                "phoneOriginal", "9876543210",
                                "eventTimestamp", Instant.now().minusSeconds(300).toString(),
                                "deviceTimezoneOffset", "+05:30",
                                "durationSeconds", 125,
                                "simSource", "SIM 1"),
                        Map.of(
                                "clientEventUuid", call2Uuid.toString(),
                                "callType", "MISSED",
                                "phoneOriginal", "09123456789",
                                "eventTimestamp", Instant.now().minusSeconds(120).toString(),
                                "durationSeconds", 0,
                                "simSource", "SIM 2"),
                        Map.of(
                                "clientEventUuid", UUID.randomUUID().toString(),
                                "callType", "OUTGOING",
                                "phoneOriginal", "9811122233",
                                "eventTimestamp", Instant.now().minusSeconds(60).toString(),
                                "durationSeconds", -10))));

        MvcResult syncRes1 = mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1DeviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(syncBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptedCount").value(2))
                .andExpect(jsonPath("$.duplicateCount").value(0))
                .andExpect(jsonPath("$.rejectedCount").value(1))
                .andReturn();

        String call1Id = objectMapper.readTree(syncRes1.getResponse().getContentAsString())
                .get("results").get(0).get("callEventId").asText();

        // Resending same two valid events is acknowledged idempotently with zero duplicates
        String replayBody = objectMapper.writeValueAsString(Map.of(
                "events", List.of(
                        Map.of(
                                "clientEventUuid", call1Uuid.toString(),
                                "callType", "INCOMING",
                                "phoneOriginal", "9876543210",
                                "eventTimestamp", Instant.now().minusSeconds(300).toString(),
                                "durationSeconds", 125),
                        Map.of(
                                "clientEventUuid", call2Uuid.toString(),
                                "callType", "MISSED",
                                "phoneOriginal", "09123456789",
                                "eventTimestamp", Instant.now().minusSeconds(120).toString(),
                                "durationSeconds", 0))));

        mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1DeviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(replayBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptedCount").value(0))
                .andExpect(jsonPath("$.duplicateCount").value(2));

        // Emp2 syncs 1 call on Team 2
        mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp2DeviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "events", List.of(Map.of(
                                        "clientEventUuid", UUID.randomUUID().toString(),
                                        "callType", "OUTGOING",
                                        "phoneOriginal", "9988776655",
                                        "eventTimestamp", Instant.now().minusSeconds(90).toString(),
                                        "durationSeconds", 60))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptedCount").value(1));

        // 4. Enable org phone masking and verify RBAC scopes + masking + search
        mockMvc.perform(patch("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phoneMaskingEnabled", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneMaskingEnabled").value(true));

        // Owner sees all 3 calls UNMASKED
        mockMvc.perform(get("/api/v1/call-events")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.phoneMaskingApplied").value(false));

        // Manager (Team 1) sees only Emp1's 2 calls, MASKED, and not Emp2's call
        MvcResult mgrCallsRes = mockMvc.perform(get("/api/v1/call-events")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + mgrToken)
                        .param("search", "98765"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.phoneMaskingApplied").value(true))
                .andExpect(jsonPath("$.items[0].phoneNumber").value("******3210"))
                .andReturn();
        assertThat(mgrCallsRes.getResponse().getContentAsString()).doesNotContain("9988776655");

        // Emp1 sees own calls MASKED, and cannot query Emp2's employeeId
        mockMvc.perform(get("/api/v1/call-events")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .param("employeeId", emp2UserId.toString()))
                .andExpect(status().isForbidden());

        // Billing user cannot read calls, export calls, or list devices
        mockMvc.perform(get("/api/v1/call-events")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/call-events/export")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/devices")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isForbidden());

        // CSV Export respects same masking for Employee
        MvcResult csvRes = mockMvc.perform(get("/api/v1/call-events/export")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(csvRes.getResponse().getContentAsString())
                .contains("******3210")
                .doesNotContain("9876543210")
                .doesNotContain("9988776655");

        // 5. Audited call amendment preserves raw facts (CALL-017)
        mockMvc.perform(post("/api/v1/call-events/" + call1Id + "/amendments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fieldName", "durationSeconds",
                                "amendedValue", "140",
                                "reason", "Carrier billing reconciliation"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previousValue").value("125"))
                .andExpect(jsonPath("$.amendedValue").value("140"));

        mockMvc.perform(get("/api/v1/call-events/" + call1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.durationSeconds").value(125))
                .andExpect(jsonPath("$.amendments[0].amendedValue").value("140"));

        // 6. Cross-tenant isolation: Owner B cannot access or amend Org A's call or revoke Org A's device
        mockMvc.perform(get("/api/v1/call-events/" + call1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/devices/" + emp1DeviceId + "/revoke")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerBToken))
                .andExpect(status().isNotFound());

        // 7. Device revocation blocks subsequent sync immediately (DEV-012)
        mockMvc.perform(post("/api/v1/devices/" + emp1DeviceId + "/revoke")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));

        mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1DeviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(replayBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("DEVICE_REVOKED"));

        // 8. Deactivating Emp2's membership blocks Emp2's device immediately too
        mockMvc.perform(patch("/api/v1/members/" + emp2MembershipId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DEACTIVATED"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp2DeviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(replayBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("DEVICE_ACCESS_DENIED"));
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

    private String createTeam(String token, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/teams")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", name))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String inviteAndAccept(
            String ownerToken, String email, String fullName, String role, String teamId) throws Exception {
        mockMvc.perform(post("/api/v1/members/invitations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                teamId == null
                                        ? Map.of("email", email, "role", role)
                                        : Map.of("email", email, "role", role, "teamId", teamId))))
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

    private UUID findMembershipIdByEmail(String ownerToken, String email) throws Exception {
        MvcResult res = mockMvc.perform(get("/api/v1/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode members = objectMapper.readTree(res.getResponse().getContentAsString());
        for (JsonNode member : members) {
            if (member.get("email").asText().equalsIgnoreCase(email)) {
                return UUID.fromString(member.get("membershipId").asText());
            }
        }
        throw new AssertionError("Member not found: " + email);
    }

    private String createPairingTokenFor(String ownerToken, UUID targetUserId) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/devices/pairing-tokens")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetUserId", targetUserId.toString()))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("pairingToken").asText();
    }

    private String pairDevice(String pairingCode, String appDeviceId, String model) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/devices/pair")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pairingToken", pairingCode,
                                "appDeviceId", appDeviceId,
                                "model", model,
                                "osVersion", "14",
                                "appVersion", "1.0.0",
                                "recordingCapable", false))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("deviceToken").asText();
    }
}
