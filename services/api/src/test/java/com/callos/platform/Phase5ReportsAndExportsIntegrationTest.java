package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.callos.platform.identity.EmailPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.ZoneId;
import java.time.ZonedDateTime;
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
class Phase5ReportsAndExportsIntegrationTest {

    @TestConfiguration
    static class EmailTestConfig {
        @Bean
        @Primary
        TestInviteCaptureEmailPort phase5TestEmailPort() {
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
    void enforcesTimezoneBoundariesExcludedNumbersFormulasSyncAndAsyncExports() throws Exception {
        // 1. Setup Org (Asia/Kolkata, default shift 09:30..18:30) with Owner, Manager(Team1), Emp1(Team1), Emp2(Team2)
        String ownerToken = registerAndCreateOrg(
                "p5-owner-" + UUID.randomUUID() + "@example.com", "Owner P5", "CallOS Reports Org");
        UUID orgId = UUID.fromString(getMe(ownerToken).get("activeOrganizationId").asText());

        String team1Id = createTeam(ownerToken, "Team Alpha");
        String team2Id = createTeam(ownerToken, "Team Beta");

        String mgrEmail = "p5-mgr-" + UUID.randomUUID() + "@example.com";
        String emp1Email = "p5-emp1-" + UUID.randomUUID() + "@example.com";
        String emp2Email = "p5-emp2-" + UUID.randomUUID() + "@example.com";

        String mgrInitial = inviteAndAccept(ownerToken, mgrEmail, "Manager One", "MANAGER", team1Id);
        String emp1Token = inviteAndAccept(ownerToken, emp1Email, "Rep One", "EMPLOYEE", team1Id);
        String emp2Token = inviteAndAccept(ownerToken, emp2Email, "Rep Two", "EMPLOYEE", team2Id);

        UUID emp1UserId = UUID.fromString(getMe(emp1Token).get("userId").asText());
        UUID emp2UserId = UUID.fromString(getMe(emp2Token).get("userId").asText());

        UUID mgrMembershipId = findMembershipIdByEmail(ownerToken, mgrEmail);
        mockMvc.perform(patch("/api/v1/members/" + mgrMembershipId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("managedTeamIds", List.of(team1Id)))))
                .andExpect(status().isOk());

        MvcResult mgrSwitch = mockMvc.perform(post("/api/v1/auth/switch-organization")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + mgrInitial)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("organizationId", orgId.toString()))))
                .andExpect(status().isOk())
                .andReturn();
        String mgrToken = objectMapper.readTree(mgrSwitch.getResponse().getContentAsString())
                .get("accessToken").asText();

        // Enable phone masking so employee report exports also mask numbers
        mockMvc.perform(patch("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phoneMaskingEnabled", true))))
                .andExpect(status().isOk());

        // 2. Enroll Emp1 & Emp2 Android devices and sync calls across IST working/non-working hours and IST midnight
        String emp1DevToken = pairDevice(createPairingTokenFor(ownerToken, emp1UserId), "dev-p5-1", "Pixel 9");
        String emp2DevToken = pairDevice(createPairingTokenFor(ownerToken, emp2UserId), "dev-p5-2", "Galaxy S24");

        ZoneId ist = ZoneId.of("Asia/Kolkata");
        // Dec 8 10:30 IST (working), Dec 8 20:00 IST (non-working), Dec 8 23:30 IST (= Dec 8 in IST even though UTC!), Dec 9 00:30 IST (= Dec 8 19:00 UTC -> falls on Dec 9 IST!)
        String dec8Working = ZonedDateTime.of(2026, 12, 8, 10, 30, 0, 0, ist).toInstant().toString();
        String dec8NonWork = ZonedDateTime.of(2026, 12, 8, 20, 0, 0, 0, ist).toInstant().toString();
        String dec8Excluded = ZonedDateTime.of(2026, 12, 8, 14, 0, 0, 0, ist).toInstant().toString();
        String dec9EarlyIst = ZonedDateTime.of(2026, 12, 9, 0, 30, 0, 0, ist).toInstant().toString();

        mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1DevToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "events", List.of(
                                        Map.of(
                                                "clientEventUuid", UUID.randomUUID().toString(),
                                                "callType", "INCOMING",
                                                "phoneOriginal", "9876543210",
                                                "eventTimestamp", dec8Working,
                                                "durationSeconds", 120),
                                        Map.of(
                                                "clientEventUuid", UUID.randomUUID().toString(),
                                                "callType", "MISSED",
                                                "phoneOriginal", "9911223344",
                                                "eventTimestamp", dec8NonWork,
                                                "durationSeconds", 0),
                                        Map.of(
                                                "clientEventUuid", UUID.randomUUID().toString(),
                                                "callType", "OUTGOING",
                                                "phoneOriginal", "09811100099",
                                                "eventTimestamp", dec8Excluded,
                                                "durationSeconds", 45),
                                        Map.of(
                                                "clientEventUuid", UUID.randomUUID().toString(),
                                                "callType", "OUTGOING",
                                                "phoneOriginal", "9822001122",
                                                "eventTimestamp", dec9EarlyIst,
                                                "durationSeconds", 0))))))
                .andExpect(status().isOk());

        // Emp2 (Team Beta) syncs a call that Manager Alpha must NOT see
        mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp2DevToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "events", List.of(Map.of(
                                        "clientEventUuid", UUID.randomUUID().toString(),
                                        "callType", "INCOMING",
                                        "phoneOriginal", "9111222333",
                                        "eventTimestamp", dec8Working,
                                        "durationSeconds", 60))))))
                .andExpect(status().isOk());

        // 3. Excluded numbers management: Employee forbidden; Owner excludes 09811100099
        mockMvc.perform(post("/api/v1/reports/excluded-numbers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phoneNumber", "9811100099"))))
                .andExpect(status().isForbidden());

        MvcResult addExcl = mockMvc.perform(post("/api/v1/reports/excluded-numbers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "phoneNumber", "+91 98111-00099",
                                "reason", "Internal HR desk"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phoneNormalized").value("+919811100099"))
                .andReturn();
        String exclId = objectMapper.readTree(addExcl.getResponse().getContentAsString()).get("id").asText();

        // 4. Org timezone boundary test (Dec 8 IST only excludes Dec 9 00:30 IST) + Exclusions (EXC-003)
        // Owner sees Emp1 (2 non-excluded Dec 8 calls) + Emp2 (1 Dec 8 call) = 3 calls, 1 omitted!
        mockMvc.perform(get("/api/v1/reports/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("fromDate", "2026-12-08")
                        .param("toDate", "2026-12-08"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.excludedCallsOmitted").value(1))
                .andExpect(jsonPath("$.kpis.totalCalls").value(3))
                .andExpect(jsonPath("$.kpis.connectedCalls").value(2))
                .andExpect(jsonPath("$.kpis.neverAttendedCount").value(1))
                .andExpect(jsonPath("$.kpis.workingHoursCalls").value(2))
                .andExpect(jsonPath("$.kpis.nonWorkingHoursCalls").value(1))
                .andExpect(jsonPath("$.dayWiseBreakdown.length()").value(1))
                .andExpect(jsonPath("$.hourlyBreakdown.length()").value(24));

        // Verify Dec 9 00:30 IST appears strictly on 2026-12-09 and triggers Not Picked Up by Client
        mockMvc.perform(get("/api/v1/reports/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .param("fromDate", "2026-12-09")
                        .param("toDate", "2026-12-09"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.totalCalls").value(1))
                .andExpect(jsonPath("$.kpis.notPickedUpByClientCount").value(1));

        // Manager Alpha sees Team Alpha (Emp1: 3 non-excluded total across dates), excludes Emp2!
        mockMvc.perform(get("/api/v1/reports/call-history")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.excludedCallsOmitted").value(1))
                .andExpect(jsonPath("$.phoneMaskingApplied").value(true));

        // Call Logs STILL shows excluded number 09811100099 per TBD-008/021!
        mockMvc.perform(get("/api/v1/call-events")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .param("search", "9811100099"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // 5. Synchronous CSV & XLSX Export (<= 1,000 rows -> 200 OK)
        MvcResult syncCsv = mockMvc.perform(post("/api/v1/exports/reports")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "exportType", "CALL_HISTORY_REPORT",
                                "format", "CSV"))))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(syncCsv.getResponse().getContentAsString())
                .contains("******3210")
                .doesNotContain("9811100099")
                .doesNotContain("9111222333");

        // 6. Async XLSX Export workflow (forceAsync=true): QUEUED -> Worker Process -> COMPLETED -> Download Token -> Download
        MvcResult queueRes = mockMvc.perform(post("/api/v1/exports/reports")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "exportType", "CALL_HISTORY_REPORT",
                                "format", "XLSX",
                                "forceAsync", true))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();
        String jobId = objectMapper.readTree(queueRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/exports/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isNoContent());

        // Second sweep must be idempotent and never re-claim completed jobs
        mockMvc.perform(post("/api/v1/exports/process-pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/exports/" + jobId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.rowCount").value(3));

        // Emp2 cannot inspect or download Emp1's export job (EXP-007)
        mockMvc.perform(get("/api/v1/exports/" + jobId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp2Token))
                .andExpect(status().isForbidden());

        MvcResult urlRes = mockMvc.perform(post("/api/v1/exports/" + jobId + "/download-url")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.downloadUrl").isNotEmpty())
                .andReturn();
        String downloadPath = objectMapper.readTree(urlRes.getResponse().getContentAsString())
                .get("downloadUrl").asText();

        MvcResult xlsxDownload = mockMvc.perform(get(downloadPath)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andReturn();
        byte[] xlsxBytes = xlsxDownload.getResponse().getContentAsByteArray();
        assertThat(xlsxBytes.length).isGreaterThan(100);
        assertThat(xlsxBytes[0]).isEqualTo((byte) 'P');
        assertThat(xlsxBytes[1]).isEqualTo((byte) 'K');

        // Clean up excluded number as Owner
        mockMvc.perform(delete("/api/v1/reports/excluded-numbers/" + exclId)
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
                                "osVersion", "15",
                                "appVersion", "1.0.0",
                                "recordingCapable", false))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("deviceToken").asText();
    }
}
