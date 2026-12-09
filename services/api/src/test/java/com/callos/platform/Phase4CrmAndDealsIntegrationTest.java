package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
class Phase4CrmAndDealsIntegrationTest {

    @TestConfiguration
    static class EmailTestConfig {
        @Bean
        @Primary
        TestInviteCaptureEmailPort phase4TestEmailPort() {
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
    void supportsFullPhase4CrmContactsMergeFollowUpsCallsLinkageDealsLifecycleAndRbac()
            throws Exception {
        // 1. Setup Org with Owner, Team 1 (Manager + Emp1), Team 2 (Emp2), and phone masking enabled
        String ownerToken = registerAndCreateOrg(
                "p4-owner-" + UUID.randomUUID() + "@example.com", "Owner P4", "CallOS CRM Org");
        UUID orgId = UUID.fromString(getMe(ownerToken).get("activeOrganizationId").asText());

        String team1Id = createTeam(ownerToken, "Team Alpha");
        String team2Id = createTeam(ownerToken, "Team Beta");

        String mgrEmail = "p4-mgr-" + UUID.randomUUID() + "@example.com";
        String emp1Email = "p4-emp1-" + UUID.randomUUID() + "@example.com";
        String emp2Email = "p4-emp2-" + UUID.randomUUID() + "@example.com";

        String mgrInitial = inviteAndAccept(ownerToken, mgrEmail, "Manager Alpha", "MANAGER", team1Id);
        String emp1Token = inviteAndAccept(ownerToken, emp1Email, "Emp One", "EMPLOYEE", team1Id);
        String emp2Token = inviteAndAccept(ownerToken, emp2Email, "Emp Two", "EMPLOYEE", team2Id);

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

        // Enable phone masking on org to verify CRM/Deal phone masking for Employee & Manager
        mockMvc.perform(patch("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("phoneMaskingEnabled", true))))
                .andExpect(status().isOk());

        // 2. Verify configurable lead statuses seeded & custom status added by Owner (CRM-007)
        mockMvc.perform(get("/api/v1/lead-statuses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6));

        mockMvc.perform(post("/api/v1/lead-statuses")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "label", "Proposal Sent",
                                "colorToken", "amber"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("PROPOSAL_SENT"));

        // 3. Pair Emp1 Android device & sync first call BEFORE contact exists
        String emp1Pair = createPairingTokenFor(ownerToken, emp1UserId);
        String emp1DeviceToken = pairDevice(emp1Pair, "android-p4-emp1", "Pixel 9");

        UUID call1Uuid = UUID.randomUUID();
        MvcResult sync1 = mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1DeviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "events", List.of(Map.of(
                                        "clientEventUuid", call1Uuid.toString(),
                                        "callType", "INCOMING",
                                        "phoneOriginal", "9876543210",
                                        "eventTimestamp", Instant.now().minusSeconds(600).toString(),
                                        "durationSeconds", 180,
                                        "simSource", "SIM 1"))))))
                .andExpect(status().isOk())
                .andReturn();
        String call1Id = objectMapper.readTree(sync1.getResponse().getContentAsString())
                .get("results").get(0).get("callEventId").asText();

        // 4. Emp1 creates contact with +91 98765-43210 -> auto-associates call1! (CRM-003, CRM-004)
        MvcResult createContactRes = mockMvc.perform(post("/api/v1/contacts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Aarav Mehta",
                                "phones", List.of(
                                        Map.of("label", "MOBILE", "phoneNumber", "98765 43210", "isPrimary", true),
                                        Map.of("label", "WORK", "phoneNumber", "+919876500001", "isPrimary", false)),
                                "email", "aarav@client.test",
                                "company", "Mehta Traders",
                                "leadStatus", "INTERESTED",
                                "tags", List.of("enterprise", "inbound"),
                                "customFields", Map.of("city", "Pune")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.primaryPhone").value("*******3210"))
                .andExpect(jsonPath("$.phoneMasked").value(true))
                .andExpect(jsonPath("$.timeline[0].type").isNotEmpty())
                .andReturn();
        String primaryContactId = objectMapper.readTree(createContactRes.getResponse().getContentAsString())
                .get("id").asText();

        // Sync a second call AFTER contact exists -> CallEventSyncService auto-matches immediately!
        MvcResult sync2 = mockMvc.perform(post("/api/v1/call-events/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1DeviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "events", List.of(Map.of(
                                        "clientEventUuid", UUID.randomUUID().toString(),
                                        "callType", "OUTGOING",
                                        "phoneOriginal", "+919876543210",
                                        "eventTimestamp", Instant.now().minusSeconds(120).toString(),
                                        "durationSeconds", 95,
                                        "simSource", "SIM 1"))))))
                .andExpect(status().isOk())
                .andReturn();
        String call2Id = objectMapper.readTree(sync2.getResponse().getContentAsString())
                .get("results").get(0).get("callEventId").asText();

        mockMvc.perform(get("/api/v1/call-events/" + call1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactId").value(primaryContactId))
                .andExpect(jsonPath("$.contactName").value("Aarav Mehta"))
                .andExpect(jsonPath("$.leadStatus").value("INTERESTED"));

        mockMvc.perform(get("/api/v1/call-events/" + call2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactId").value(primaryContactId));

        // 5. Duplicate detection (CRM-005) & Audited Contact Merge (CRM-006)
        MvcResult dupRes = mockMvc.perform(post("/api/v1/contacts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Aarav M Duplicate",
                                "phones", List.of(
                                        Map.of("label", "MOBILE", "phoneNumber", "9876543210", "isPrimary", true),
                                        Map.of("label", "ALT", "phoneNumber", "+919811199988", "isPrimary", false))))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.duplicateCandidates[0].id").value(primaryContactId))
                .andReturn();
        String dupContactId = objectMapper.readTree(dupRes.getResponse().getContentAsString())
                .get("id").asText();

        mockMvc.perform(post("/api/v1/contacts/" + primaryContactId + "/merge")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "sourceContactId", dupContactId,
                                "reason", "Verified duplicate lead"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phones.length()").value(3));

        // 6. Notes (CRM-008), Lead Status transition from Call (CALL-009), Follow-up UTC lifecycle (CRM-009/010)
        mockMvc.perform(post("/api/v1/call-events/" + call2Id + "/notes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "body", "Discussed 50 seats pricing tier"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contactId").value(primaryContactId));

        mockMvc.perform(put("/api/v1/call-events/" + call2Id + "/lead-status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("leadStatus", "PROPOSAL_SENT"))))
                .andExpect(status().isNoContent());

        Instant dueUtc = Instant.now().plusSeconds(7200);
        MvcResult followUpRes = mockMvc.perform(post("/api/v1/follow-ups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "callEventId", call2Id,
                                "title", "Send commercial proposal",
                                "notes", "Include annual discount option",
                                "dueAt", dueUtc.toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contactId").value(primaryContactId))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        String followUpId = objectMapper.readTree(followUpRes.getResponse().getContentAsString())
                .get("id").asText();

        // Call Logs reflects contact, custom lead status, notes preview & nextFollowUpAt
        mockMvc.perform(get("/api/v1/call-events")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].leadStatus").value("PROPOSAL_SENT"))
                .andExpect(jsonPath("$.items[0].notesPreview").value("Discussed 50 seats pricing tier"))
                .andExpect(jsonPath("$.items[0].nextFollowUpAt").isNotEmpty());

        mockMvc.perform(patch("/api/v1/follow-ups/" + followUpId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "COMPLETED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        // 7. Opportunity / Deal workflow: create, Close Won, Reopen with history preserved (DEAL-001..011)
        MvcResult oppCreate = mockMvc.perform(post("/api/v1/opportunities")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contactId", primaryContactId,
                                "title", "Mehta 50-Seat Annual",
                                "amount", 120000.50,
                                "currency", "INR"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andReturn();
        String oppId = objectMapper.readTree(oppCreate.getResponse().getContentAsString())
                .get("id").asText();

        mockMvc.perform(post("/api/v1/opportunities/" + oppId + "/close")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "outcome", "CLOSED_WON",
                                "closeReason", "PO signed and advance received"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED_WON"))
                .andExpect(jsonPath("$.closeCount").value(1))
                .andExpect(jsonPath("$.actualCloseAt").isNotEmpty());

        mockMvc.perform(post("/api/v1/opportunities/" + oppId + "/reopen")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "Customer upgrading seat count"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REOPENED"))
                .andExpect(jsonPath("$.closeCount").value(1))
                .andExpect(jsonPath("$.actualCloseAt").isNotEmpty())
                .andExpect(jsonPath("$.history.length()").value(3));

        // 8. Opportunities summary metrics + Manager vs Outsider Employee RBAC scope verification
        MvcResult emp2ContactRes = mockMvc.perform(post("/api/v1/contacts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Beta Outsider Contact",
                                "phones", List.of(Map.of("label", "MOBILE", "phoneNumber", "9111222333", "isPrimary", true)),
                                "ownerUserId", emp2UserId.toString()))))
                .andExpect(status().isCreated())
                .andReturn();
        String emp2ContactId = objectMapper.readTree(emp2ContactRes.getResponse().getContentAsString())
                .get("id").asText();

        // Emp1 (own scope) cannot view Emp2's contact
        mockMvc.perform(get("/api/v1/contacts/" + emp2ContactId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isForbidden());

        // Manager Alpha (Team Alpha) can view Emp1's deal, but cannot view Emp2's Team Beta contact
        mockMvc.perform(get("/api/v1/opportunities")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.reopenedDeals").value(1))
                .andExpect(jsonPath("$.items[0].totalCalls").value(2))
                .andExpect(jsonPath("$.items[0].contactPhone").value("*******3210"));

        mockMvc.perform(get("/api/v1/contacts/" + emp2ContactId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + mgrToken))
                .andExpect(status().isForbidden());

        // Owner sees unmasked contact phones & full timeline
        MvcResult timelineRes = mockMvc.perform(get("/api/v1/contacts/" + primaryContactId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneMasked").value(false))
                .andExpect(jsonPath("$.primaryPhone").value("98765 43210"))
                .andReturn();
        assertThat(objectMapper.readTree(timelineRes.getResponse().getContentAsString())
                .get("timeline").size()).isGreaterThanOrEqualTo(5);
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
