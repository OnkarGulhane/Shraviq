package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.callos.platform.billing.MockPaymentProviderAdapter;
import com.callos.platform.identity.EmailPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.charset.StandardCharsets;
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
class Phase9BillingAndInvoicesIntegrationTest {

    private static final String TEST_WEBHOOK_SECRET = "test-razorpay-webhook-secret";

    @TestConfiguration
    static class EmailTestConfig {
        @Bean
        @Primary
        TestInviteCaptureEmailPort phase9TestEmailPort() {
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
    void setUp() {
        emailPort.clear();
    }

    @Test
    void enforcesBillingRbacVerifiedWebhooksIdempotencyGstInvoicesPdfAndSeatLimits()
            throws Exception {
        String ownerToken = registerAndCreateOrg(
                "p9-owner-" + UUID.randomUUID() + "@example.com", "Owner P9", "Shraviq Billing Org");
        String billingToken = inviteAndAccept(
                ownerToken, "p9-bill-" + UUID.randomUUID() + "@example.com", "Finance Lead", "BILLING_USER");
        String adminToken = inviteAndAccept(
                ownerToken, "p9-admin-" + UUID.randomUUID() + "@example.com", "Ops Admin", "ADMIN");
        String empToken = inviteAndAccept(
                ownerToken, "p9-emp-" + UUID.randomUUID() + "@example.com", "Sales Rep", "EMPLOYEE");

        // Configure intra-state Maharashtra + buyer GSTIN on organization
        mockMvc.perform(patch("/api/v1/organizations/current")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "taxId", "27AAAPL1234C1ZV",
                                "state", "Maharashtra",
                                "country", "India",
                                "city", "Pune"))))
                .andExpect(status().isOk());

        // 1. BILL-013: Only OWNER and BILLING_USER have billing.manage; ADMIN & EMPLOYEE get 403
        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + empToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription.planCode").value("TRIAL"))
                .andExpect(jsonPath("$.subscription.status").value("TRIALING"))
                .andExpect(jsonPath("$.subscription.usedSeats").value(4))
                .andExpect(jsonPath("$.availablePlans.length()").value(3))
                .andExpect(jsonPath("$.availableAddons.length()").value(2));

        // 2. Downgrade/seat conflict check: cannot checkout for fewer than 4 used seats
        mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkoutType", "PLAN_CHANGE",
                                "planCode", "GROWTH",
                                "billingCycle", "MONTHLY",
                                "seatCount", 2))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOWNGRADE_SEAT_CONFLICT"));

        // 3. Create valid GROWTH checkout (4 seats * Rs.999 = Rs.3996 subtotal + 18% GST = 471528 paise)
        MvcResult checkoutRes = mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkoutType", "PLAN_CHANGE",
                                "planCode", "GROWTH",
                                "billingCycle", "MONTHLY",
                                "seatCount", 4))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.subtotalPaise").value(399600))
                .andExpect(jsonPath("$.cgstPaise").value(35964))
                .andExpect(jsonPath("$.sgstPaise").value(35964))
                .andExpect(jsonPath("$.igstPaise").value(0))
                .andExpect(jsonPath("$.totalPaise").value(471528))
                .andReturn();
        JsonNode checkoutJson = objectMapper.readTree(checkoutRes.getResponse().getContentAsString());
        String orderId = checkoutJson.get("providerOrderId").asText();

        // BILL-014: Checkout alone NEVER unlocks paid plan or quota!
        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription.planCode").value("TRIAL"))
                .andExpect(jsonPath("$.subscription.status").value("TRIALING"));

        // 4. BILL-007: Forged webhook signature MUST fail 401
        String capturedPayload = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt_p9_capture_1",
                "eventType", "payment.captured",
                "providerOrderId", orderId,
                "providerPaymentId", "pay_p9_1",
                "paymentMethod", "UPI",
                "amountPaise", 471528L));

        mockMvc.perform(post("/api/v1/billing/webhooks/gateway")
                        .header("X-Razorpay-Signature", "forged_bad_sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(capturedPayload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_PAYMENT_SIGNATURE"));

        // 5. Verified HMAC payment.captured webhook activates plan, issues GST invoice + PDF
        String validCaptureSig = MockPaymentProviderAdapter.signPayloadHex(TEST_WEBHOOK_SECRET, capturedPayload);
        mockMvc.perform(post("/api/v1/billing/webhooks/gateway")
                        .header("X-Razorpay-Signature", validCaptureSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(capturedPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.duplicateIgnored").value(false))
                .andExpect(jsonPath("$.processingStatus").value("PROCESSED"));

        // BILL-008: Duplicate webhook eventId is idempotent and ignored cleanly
        mockMvc.perform(post("/api/v1/billing/webhooks/gateway")
                        .header("X-Razorpay-Signature", validCaptureSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(capturedPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicateIgnored").value(true));

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription.planCode").value("GROWTH"))
                .andExpect(jsonPath("$.subscription.status").value("ACTIVE"))
                .andExpect(jsonPath("$.subscription.seatLimit").value(4))
                .andExpect(jsonPath("$.subscription.totalStorageBytes").value(26843545600L));

        // 6. Purchase 10 GB Storage Add-on -> storage expands to 35 GB
        MvcResult addonCheckout = mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkoutType", "ADDON_PURCHASE",
                                "addonCode", "ADDON_STORAGE_10GB",
                                "quantity", 1))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode addonJson = objectMapper.readTree(addonCheckout.getResponse().getContentAsString());
        String addonWebhook = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt_p9_addon_1",
                "eventType", "payment.captured",
                "providerOrderId", addonJson.get("providerOrderId").asText(),
                "providerPaymentId", "pay_p9_addon_1",
                "paymentMethod", "CARD",
                "amountPaise", addonJson.get("totalPaise").asLong()));
        mockMvc.perform(post("/api/v1/billing/webhooks/gateway")
                        .header("X-Razorpay-Signature",
                                MockPaymentProviderAdapter.signPayloadHex(TEST_WEBHOOK_SECRET, addonWebhook))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addonWebhook))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription.totalStorageBytes").value(37580963840L));

        // 7. Backend seat quota enforced: 4/4 used, inviting 5th member MUST fail 402 SEAT_LIMIT_EXCEEDED
        mockMvc.perform(post("/api/v1/members/invitations")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "p9-5th-user@example.com",
                                "role", "EMPLOYEE"))))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SEAT_LIMIT_EXCEEDED"));

        // 8. Payments & GST Invoice + authenticated PDF download (BILL-009..012)
        mockMvc.perform(get("/api/v1/billing/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        MvcResult invoicesRes = mockMvc.perform(get("/api/v1/billing/invoices")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn();
        JsonNode firstInvoice = objectMapper.readTree(invoicesRes.getResponse().getContentAsString()).get(0);
        String invoiceId = firstInvoice.get("id").asText();
        String invoiceNum = firstInvoice.get("invoiceNumber").asText();
        assertThat(invoiceNum).startsWith("INV-");

        MvcResult dlUrlRes = mockMvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/download-url")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isOk())
                .andReturn();
        String downloadUrl = objectMapper.readTree(dlUrlRes.getResponse().getContentAsString())
                .get("downloadUrl").asText();

        mockMvc.perform(get("/api/v1/billing/invoices/" + invoiceId + "/download?token=bad_token")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isForbidden());

        MvcResult pdfRes = mockMvc.perform(get(downloadUrl)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andReturn();
        String pdfText = new String(pdfRes.getResponse().getContentAsByteArray(), StandardCharsets.US_ASCII);
        assertThat(pdfText).startsWith("%PDF-1.4");
        assertThat(pdfText).contains(invoiceNum);
        assertThat(pdfText).contains("27AAAPL1234C1ZV");

        // 9. Partial refund + Failed payment grace window + Cancellation (BILL-015)
        String refundPayload = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt_p9_refund_1",
                "eventType", "refund.processed",
                "providerPaymentId", "pay_p9_1",
                "refundAmountPaise", 10000L));
        mockMvc.perform(post("/api/v1/billing/webhooks/gateway")
                        .header("X-Razorpay-Signature",
                                MockPaymentProviderAdapter.signPayloadHex(TEST_WEBHOOK_SECRET, refundPayload))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refundPayload))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/billing/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + billingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].status").value("PARTIALLY_REFUNDED"));

        MvcResult failedCheckout = mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkoutType", "SEAT_ADDON",
                                "seatCount", 1))))
                .andExpect(status().isCreated())
                .andReturn();
        String failedOrderId = objectMapper.readTree(failedCheckout.getResponse().getContentAsString())
                .get("providerOrderId").asText();
        String failedWebhook = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt_p9_fail_1",
                "eventType", "payment.failed",
                "providerOrderId", failedOrderId,
                "providerPaymentId", "pay_p9_fail_1",
                "failureCode", "INSUFFICIENT_FUNDS",
                "failureReason", "Card declined"));
        mockMvc.perform(post("/api/v1/billing/webhooks/gateway")
                        .header("X-Razorpay-Signature",
                                MockPaymentProviderAdapter.signPayloadHex(TEST_WEBHOOK_SECRET, failedWebhook))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(failedWebhook))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/billing/subscription")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription.status").value("PAST_DUE"))
                .andExpect(jsonPath("$.subscription.graceUntil").isNotEmpty());

        mockMvc.perform(post("/api/v1/billing/subscription/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "Switching annual cycle"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelAtPeriodEnd").value(true));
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
}
