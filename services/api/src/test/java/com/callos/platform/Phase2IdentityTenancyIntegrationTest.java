package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.callos.platform.identity.EmailPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.net.URI;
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
class Phase2IdentityTenancyIntegrationTest {

    @TestConfiguration
    static class EmailTestConfig {
        @Bean
        @Primary
        CapturingEmailPort capturingEmailPort() {
            return new CapturingEmailPort();
        }
    }

    static class CapturingEmailPort implements EmailPort {
        final List<InvitationEmail> invitations = new CopyOnWriteArrayList<>();
        final List<PasswordResetEmail> passwordResets = new CopyOnWriteArrayList<>();

        @Override
        public void sendInvitationEmail(InvitationEmail email) {
            invitations.add(email);
        }

        @Override
        public void sendPasswordResetEmail(PasswordResetEmail email) {
            passwordResets.add(email);
        }

        void clear() {
            invitations.clear();
            passwordResets.clear();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CapturingEmailPort emailPort;

    @BeforeEach
    void resetCapturedEmails() {
        emailPort.clear();
    }

    @Test
    void enforcesAuthRefreshRotationReuseDetectionAndPasswordReset() throws Exception {
        String email = "owner-" + UUID.randomUUID() + "@example.com";

        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "fullName", "Test Owner",
                                "password", "SecurePass1"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();

        Cookie refreshCookie1 = regResult.getResponse().getCookie("callos_refresh");
        assertThat(refreshCookie1).isNotNull();
        assertThat(refreshCookie1.isHttpOnly()).isTrue();

        // Missing CSRF header must be rejected on cookie refresh endpoint
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(refreshCookie1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_VALIDATION_FAILED"));

        // Valid rotation issues a fresh cookie
        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie1)
                        .header("Origin", "http://localhost:3000")
                        .header("X-Requested-With", "callos-web"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();

        Cookie refreshCookie2 = refreshResult.getResponse().getCookie("callos_refresh");
        assertThat(refreshCookie2).isNotNull();
        assertThat(refreshCookie2.getValue()).isNotEqualTo(refreshCookie1.getValue());

        // Reusing refreshCookie1 triggers reuse detection and revokes the entire session family
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie1)
                        .header("Origin", "http://localhost:3000")
                        .header("X-Requested-With", "callos-web"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_REVOKED"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie2)
                        .header("Origin", "http://localhost:3000")
                        .header("X-Requested-With", "callos-web"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_REVOKED"));

        // Forgot password is non-enumerating for unknown accounts
        mockMvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "nobody-" + UUID.randomUUID() + "@example.com"))))
                .andExpect(status().isAccepted());
        assertThat(emailPort.passwordResets).isEmpty();

        // Forgot password for real user delivers reset link token
        mockMvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isAccepted());

        assertThat(emailPort.passwordResets).hasSize(1);
        String resetToken = extractTokenParam(emailPort.passwordResets.get(0).resetUrl());

        mockMvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", resetToken,
                                "newPassword", "ResetPass99"))))
                .andExpect(status().isOk());

        // Reusing reset token fails
        mockMvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", resetToken,
                                "newPassword", "AnotherPass99"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));

        // Old password fails, new password succeeds
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "SecurePass1"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "ResetPass99"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void enforcesCrossTenantIsolationRbacBoundariesOrgSettingsAndDeactivation() throws Exception {
        // Owner A creates Org A
        String ownerAEmail = "ownera-" + UUID.randomUUID() + "@example.com";
        String ownerAToken = registerAndCreateOrg(ownerAEmail, "Owner A", "Alpha Sales Pvt Ltd");

        JsonNode meA = getMe(ownerAToken);
        UUID orgAId = UUID.fromString(meA.get("activeOrganizationId").asText());
        String orgACode = meA.get("memberships").get(0).get("organizationCode").asText();
        assertThat(orgACode).startsWith("ORG-");

        // Owner B creates Org B
        String ownerBEmail = "ownerb-" + UUID.randomUUID() + "@example.com";
        String ownerBToken = registerAndCreateOrg(ownerBEmail, "Owner B", "Beta Corp");
        JsonNode meB = getMe(ownerBToken);
        UUID orgBId = UUID.fromString(meB.get("activeOrganizationId").asText());
        UUID ownerBMembershipId =
                UUID.fromString(meB.get("memberships").get(0).get("membershipId").asText());

        // Cross-tenant header access by Owner A targeting Org B must fail with 403
        mockMvc.perform(get("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .header("X-Organization-Id", orgBId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORGANIZATION_ACCESS_DENIED"));

        // Owner A cannot mutate Org B membership by guessing Org B's membership ID
        mockMvc.perform(patch("/api/v1/members/" + ownerBMembershipId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DEACTIVATED"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));

        // Organization code is immutable (SET-003) and cannot be altered
        mockMvc.perform(patch("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("organizationCode", "ORG-HACKED"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ORGANIZATION_CODE_IMMUTABLE"));

        // Valid organization settings update (GSTIN, timezone, working hours, phone masking)
        mockMvc.perform(patch("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "taxId", "27AABCU9603R1ZM",
                                "timezone", "Asia/Kolkata",
                                "workingStartTime", "09:00:00",
                                "workingEndTime", "18:00:00",
                                "breakDurationMinutes", 45,
                                "phoneMaskingEnabled", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taxId").value("27AABCU9603R1ZM"))
                .andExpect(jsonPath("$.phoneMaskingEnabled").value(true));

        // Create two teams in Org A for Manager team scope test
        String team1Id = createTeam(ownerAToken, "Inbound Desk");
        String team2Id = createTeam(ownerAToken, "Enterprise Outbound");

        // Invite Manager -> Team 1, Employee 1 -> Team 1, Employee 2 -> Team 2, Billing User
        String managerEmail = "mgr-" + UUID.randomUUID() + "@example.com";
        String emp1Email = "emp1-" + UUID.randomUUID() + "@example.com";
        String emp2Email = "emp2-" + UUID.randomUUID() + "@example.com";
        String billingEmail = "bill-" + UUID.randomUUID() + "@example.com";

        String managerToken = inviteAndAccept(ownerAToken, managerEmail, "Manager One", "MANAGER", team1Id);
        String emp1Token = inviteAndAccept(ownerAToken, emp1Email, "Employee One", "EMPLOYEE", team1Id);
        inviteAndAccept(ownerAToken, emp2Email, "Employee Two", "EMPLOYEE", team2Id);
        String billingToken = inviteAndAccept(ownerAToken, billingEmail, "Billing User", "BILLING_USER", null);

        // Assign Team 1 as managed team for Manager One
        UUID managerMembershipId = findMembershipIdByEmail(ownerAToken, managerEmail);
        UUID emp1MembershipId = findMembershipIdByEmail(ownerAToken, emp1Email);

        mockMvc.perform(patch("/api/v1/members/" + managerMembershipId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "managedTeamIds", List.of(team1Id)))))
                .andExpect(status().isOk());

        // Refresh manager token so managedTeamIds are active, then list members -> only Team 1 visible (not Team 2 / Billing)
        MvcResult mgrRefresh = mockMvc.perform(post("/api/v1/auth/switch-organization")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("organizationId", orgAId.toString()))))
                .andExpect(status().isOk())
                .andReturn();
        String refreshedMgrToken = objectMapper.readTree(mgrRefresh.getResponse().getContentAsString())
                .get("accessToken").asText();

        MvcResult mgrMembersRes = mockMvc.perform(get("/api/v1/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshedMgrToken))
                .andExpect(status().isOk())
                .andReturn();
        String mgrMembersJson = mgrMembersRes.getResponse().getContentAsString();
        assertThat(mgrMembersJson).contains(emp1Email).doesNotContain(emp2Email).doesNotContain(billingEmail);

        // Employee & Billing user are blocked from audit logs, settings mutations, and member management
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/members")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isForbidden());

        // Owner views audit log cleanly
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.totalElements").isNumber());

        // Deactivating Employee 1 immediately blocks further org requests even with valid bearer JWT (ORG-007)
        mockMvc.perform(patch("/api/v1/members/" + emp1MembershipId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DEACTIVATED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEACTIVATED"));

        mockMvc.perform(get("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + emp1Token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORGANIZATION_ACCESS_DENIED"));
    }

    @Test
    void rateLimitsExcessiveLoginAttempts() throws Exception {
        String email = "ratelimit-" + UUID.randomUUID() + "@example.com";
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", email,
                                    "password", "WrongPass1"))))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "WrongPass1"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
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
        Map<String, Object> body = teamId == null
                ? Map.of("email", email, "role", role)
                : Map.of("email", email, "role", role, "teamId", teamId);

        mockMvc.perform(post("/api/v1/members/invitations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated());

        EmailPort.InvitationEmail sent = emailPort.invitations.stream()
                .filter(inv -> inv.toEmail().equalsIgnoreCase(email))
                .findFirst()
                .orElseThrow();
        String token = extractTokenParam(sent.acceptUrl());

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

    private String extractTokenParam(String url) {
        String query = URI.create(url).getQuery();
        for (String pair : query.split("&")) {
            if (pair.startsWith("token=")) {
                return pair.substring("token=".length());
            }
        }
        throw new AssertionError("Missing token in URL: " + url);
    }
}
