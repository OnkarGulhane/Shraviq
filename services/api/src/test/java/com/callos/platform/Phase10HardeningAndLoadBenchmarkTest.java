package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.callos.platform.api.v1.error.RateLimitExceededException;
import com.callos.platform.billing.BillingInvoiceRepository;
import com.callos.platform.billing.MockPaymentProviderAdapter;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.calls.CallType;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.exports.ExportFormat;
import com.callos.platform.exports.ExportJobEntity;
import com.callos.platform.exports.ExportJobRepository;
import com.callos.platform.exports.ExportJobStatus;
import com.callos.platform.exports.ExportType;
import com.callos.platform.identity.EmailPort;
import com.callos.platform.recordings.RecordingEntity;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.recordings.RecordingSourceType;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.security.JdbcDistributedRateLimiter;
import com.callos.platform.storage.StoragePort;
import com.callos.platform.transcription.TranscriptEntity;
import com.callos.platform.transcription.TranscriptRepository;
import com.callos.platform.transcription.TranscriptionJobEntity;
import com.callos.platform.transcription.TranscriptionJobRepository;
import com.callos.platform.transcription.TranscriptionJobStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase10HardeningAndLoadBenchmarkTest {

    private static final String TEST_WEBHOOK_SECRET = "test-razorpay-webhook-secret";

    @TestConfiguration
    static class Phase10TestConfig {
        @Bean
        @Primary
        Phase10InviteCaptureEmailPort phase10TestEmailPort() {
            return new Phase10InviteCaptureEmailPort();
        }
    }

    static class Phase10InviteCaptureEmailPort implements EmailPort {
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
    private Phase10InviteCaptureEmailPort emailPort;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private CallEventRepository callEventRepository;

    @Autowired
    private RecordingRepository recordingRepository;

    @Autowired
    private TranscriptionJobRepository transcriptionJobRepository;

    @Autowired
    private TranscriptRepository transcriptRepository;

    @Autowired
    private ExportJobRepository exportJobRepository;

    @Autowired
    private BillingInvoiceRepository billingInvoiceRepository;

    @Autowired
    private StoragePort storagePort;

    @BeforeEach
    void setup() {
        emailPort.clear();
    }

    @Test
    void verifiesSecurityHeadersJdbcRateLimiterRetentionGovernanceAndLoadLatencyBudgets() throws Exception {
        // 1. Public health probes & hardened security headers vs auth-protected metrics/ops
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"))
                .andExpect(header().string("X-Permitted-Cross-Domain-Policies", "none"));

        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/ops/diagnostics"))
                .andExpect(status().isUnauthorized());

        // 2. Register Org A (Owner + Employee) and Org B (cross-tenant isolation)
        OrgSession orgA = registerAndCreateOrg(
                "ops-owner-a+" + UUID.randomUUID() + "@test.local", "Owner A", "Phase10 Org A");
        String employeeTokenA = inviteAndAccept(
                orgA.accessToken(),
                "ops-emp-a+" + UUID.randomUUID() + "@test.local",
                "Emp A",
                "EMPLOYEE");
        OrgSession orgB = registerAndCreateOrg(
                "ops-owner-b+" + UUID.randomUUID() + "@test.local", "Owner B", "Phase10 Org B");

        mockMvc.perform(get("/api/v1/ops/diagnostics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + employeeTokenA))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/metrics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken()))
                .andExpect(status().isOk());

        // 3. Distributed JDBC rate limiter backed by V10 rate_limit_counters table
        JdbcDistributedRateLimiter jdbcLimiter = new JdbcDistributedRateLimiter(jdbcTemplate, transactionTemplate);
        String rateKey = "ip-" + UUID.randomUUID();
        jdbcLimiter.assertAllowed("phase10-burst", rateKey, 3, Duration.ofMinutes(1));
        jdbcLimiter.assertAllowed("phase10-burst", rateKey, 3, Duration.ofMinutes(1));
        jdbcLimiter.assertAllowed("phase10-burst", rateKey, 3, Duration.ofMinutes(1));
        assertThatThrownBy(() -> jdbcLimiter.assertAllowed("phase10-burst", rateKey, 3, Duration.ofMinutes(1)))
                .isInstanceOf(RateLimitExceededException.class);

        // 4. Create paid GST invoice via verified checkout webhook (must stay locked across retention sweeps)
        MvcResult checkoutRes = mockMvc.perform(post("/api/v1/billing/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "checkoutType", "PLAN_CHANGE",
                                "planCode", "STARTER",
                                "billingCycle", "MONTHLY",
                                "seatCount", 3))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode checkoutJson = objectMapper.readTree(checkoutRes.getResponse().getContentAsString());
        String paidWebhook = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt_p10_" + UUID.randomUUID(),
                "eventType", "payment.captured",
                "providerOrderId", checkoutJson.get("providerOrderId").asText(),
                "providerPaymentId", "pay_p10_" + UUID.randomUUID(),
                "paymentMethod", "UPI",
                "amountPaise", checkoutJson.get("totalPaise").asLong()));
        mockMvc.perform(post("/api/v1/billing/webhooks/gateway")
                        .header("X-Razorpay-Signature",
                                MockPaymentProviderAdapter.signPayloadHex(TEST_WEBHOOK_SECRET, paidWebhook))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paidWebhook))
                .andExpect(status().isOk());

        assertThat(billingInvoiceRepository.findByOrganizationIdOrderByIssuedAtDesc(orgA.organizationId())).hasSize(1);

        // 5. Update retention policy (TBD-017 bounds) & verify validation error on invalid bounds
        mockMvc.perform(put("/api/v1/ops/retention-policy")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "callRetentionDays", 730,
                                "recordingRetentionDays", 90,
                                "exportRetentionDays", 0,
                                "webhookRetentionDays", 30,
                                "auditRetentionDays", 180))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/ops/retention-policy")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "callRetentionDays", 730,
                                "recordingRetentionDays", 90,
                                "exportRetentionDays", 3,
                                "webhookRetentionDays", 30,
                                "auditRetentionDays", 180))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.callRetentionDays").value(730))
                .andExpect(jsonPath("$.recordingRetentionDays").value(90))
                .andExpect(jsonPath("$.invoiceRetentionDays").value(2920))
                .andExpect(jsonPath("$.invoicesStatutoryLocked").value(true));

        // 6. Seed 120 call events + expired recording + LEGAL_HOLD recording + expired export for Org A
        Instant now = Instant.now();
        Instant expiredTime = now.minus(120, ChronoUnit.DAYS);
        DeviceEntity device = new DeviceEntity(
                UUID.randomUUID(),
                orgA.organizationId(),
                orgA.userId(),
                "p10-device-" + UUID.randomUUID(),
                "Pixel 8",
                "15",
                "1.0.0",
                true,
                "Phase 10 benchmark device",
                "ACTIVE",
                expiredTime,
                now);
        deviceRepository.save(device);

        List<CallEventEntity> batch = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            Instant ts = now.minus(i, ChronoUnit.MINUTES);
            batch.add(new CallEventEntity(
                    UUID.randomUUID(),
                    orgA.organizationId(),
                    device.getId(),
                    orgA.userId(),
                    UUID.randomUUID(),
                    (i % 2 == 0) ? CallType.OUTGOING : CallType.INCOMING,
                    "+91987654" + String.format("%04d", i),
                    "+91987654" + String.format("%04d", i),
                    ts,
                    "+05:30",
                    30 + (i % 90),
                    "SIM1",
                    "ANDROID_WORKMANAGER",
                    "1.0",
                    ts,
                    ts,
                    ts));
        }
        callEventRepository.saveAll(batch);

        String expiredStorageKey = orgA.organizationId() + "/recordings/p10-expired.mp3";
        String holdStorageKey = orgA.organizationId() + "/recordings/p10-hold.mp3";
        storagePort.putObject(expiredStorageKey, "ID3-expired".getBytes(StandardCharsets.UTF_8), "audio/mpeg");
        storagePort.putObject(holdStorageKey, "ID3-hold".getBytes(StandardCharsets.UTF_8), "audio/mpeg");

        UUID expiredRecId = UUID.randomUUID();
        RecordingEntity expiredRec = new RecordingEntity(
                expiredRecId,
                orgA.organizationId(),
                batch.get(0).getId(),
                orgA.userId(),
                orgA.userId(),
                RecordingSourceType.USER_UPLOAD,
                null,
                true,
                "Consent",
                RecordingStatus.AVAILABLE,
                "expired.mp3",
                "audio/mpeg",
                128L,
                10,
                "a".repeat(64),
                expiredStorageKey,
                null,
                null,
                RetentionState.ACTIVE,
                expiredTime,
                expiredTime);
        expiredRec.setRetainUntil(expiredTime);
        recordingRepository.save(expiredRec);

        TranscriptionJobEntity txJob = new TranscriptionJobEntity(
                UUID.randomUUID(),
                orgA.organizationId(),
                expiredRecId,
                orgA.userId(),
                TranscriptionJobStatus.COMPLETED,
                "en",
                "mock",
                3,
                null,
                expiredTime,
                expiredTime);
        transcriptionJobRepository.save(txJob);

        transcriptRepository.save(new TranscriptEntity(
                UUID.randomUUID(),
                orgA.organizationId(),
                expiredRecId,
                txJob.getId(),
                "Expired call transcript",
                "[]",
                "en",
                "mock",
                "mock-v1",
                0.95,
                expiredTime,
                expiredTime));

        RecordingEntity holdRec = new RecordingEntity(
                UUID.randomUUID(),
                orgA.organizationId(),
                batch.get(1).getId(),
                orgA.userId(),
                orgA.userId(),
                RecordingSourceType.USER_UPLOAD,
                null,
                true,
                "Consent",
                RecordingStatus.AVAILABLE,
                "hold.mp3",
                "audio/mpeg",
                128L,
                10,
                "b".repeat(64),
                holdStorageKey,
                null,
                null,
                RetentionState.LEGAL_HOLD,
                expiredTime,
                expiredTime);
        holdRec.setRetainUntil(expiredTime);
        recordingRepository.save(holdRec);

        String expiredExportKey = orgA.organizationId() + "/exports/p10-expired.csv";
        storagePort.putObject(expiredExportKey, "id,type\n1,OUTGOING".getBytes(StandardCharsets.UTF_8), "text/csv");
        ExportJobEntity expiredExport = new ExportJobEntity(
                UUID.randomUUID(),
                orgA.organizationId(),
                orgA.userId(),
                "OWNER",
                "[]",
                ExportType.CALL_HISTORY_REPORT,
                ExportFormat.CSV,
                "{}",
                ExportJobStatus.EXPIRED,
                expiredTime,
                expiredTime);
        expiredExport.setStorageObjectKey(expiredExportKey);
        exportJobRepository.save(expiredExport);

        // 7. Dry-run sweep counts items without purging; live sweep purges expired while preserving LEGAL_HOLD & invoice
        mockMvc.perform(post("/api/v1/ops/retention/sweep?dryRun=true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.purgedRecordings").value(1))
                .andExpect(jsonPath("$.purgedTranscripts").value(1))
                .andExpect(jsonPath("$.purgedExports").value(1))
                .andExpect(jsonPath("$.skippedLegalHoldRecordings").value(1))
                .andExpect(jsonPath("$.invoicesPreservedUnderStatutoryHold").value(true));

        assertThat(storagePort.getObject(expiredStorageKey)).isNotEmpty();
        assertThat(storagePort.getObject(holdStorageKey)).isNotEmpty();

        mockMvc.perform(post("/api/v1/ops/retention/sweep?dryRun=false")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(false))
                .andExpect(jsonPath("$.purgedRecordings").value(1))
                .andExpect(jsonPath("$.purgedTranscripts").value(1))
                .andExpect(jsonPath("$.purgedExports").value(1))
                .andExpect(jsonPath("$.skippedLegalHoldRecordings").value(1))
                .andExpect(jsonPath("$.invoicesPreservedUnderStatutoryHold").value(true));

        assertThatThrownBy(() -> storagePort.getObject(expiredStorageKey))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> storagePort.getObject(expiredExportKey))
                .isInstanceOf(RuntimeException.class);
        assertThat(storagePort.getObject(holdStorageKey)).isNotEmpty();
        assertThat(recordingRepository.findById(holdRec.getId())).isPresent();
        assertThat(billingInvoiceRepository.findByOrganizationIdOrderByIssuedAtDesc(orgA.organizationId())).hasSize(1);

        // Org B diagnostics stay isolated (0 legal holds, 0 purge runs from Org A)
        mockMvc.perform(get("/api/v1/ops/diagnostics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgB.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queueStats.legalHoldRecordings").value(0))
                .andExpect(jsonPath("$.recentPurgeRuns.length()").value(0));

        // 8. Load/Performance P95 verification & EXPLAIN query plan verification (NFR-PERF-001..003, TBD-018)
        long callsP95Ms = measureP95Millis(() -> mockMvc.perform(get("/api/v1/call-events?page=0&size=25")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(25)));
        long reportsP95Ms = measureP95Millis(() -> mockMvc.perform(get("/api/v1/reports/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.totalCalls").value(120)));
        long diagnosticsP95Ms = measureP95Millis(() -> mockMvc.perform(get("/api/v1/ops/diagnostics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + orgA.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.databaseHealthy").value(true))
                .andExpect(jsonPath("$.recentPurgeRuns.length()").value(2)));

        assertThat(callsP95Ms).isLessThan(500L);
        assertThat(reportsP95Ms).isLessThan(2000L);
        assertThat(diagnosticsP95Ms).isLessThan(500L);

        String explainPlan = jdbcTemplate.queryForObject(
                "EXPLAIN SELECT id, call_type, event_timestamp FROM call_events "
                        + "WHERE organization_id = '" + orgA.organizationId() + "' ORDER BY event_timestamp DESC",
                String.class);
        assertThat(explainPlan).isNotBlank();
    }

    @FunctionalInterface
    interface CheckedAction {
        void run() throws Exception;
    }

    private static long measureP95Millis(CheckedAction action) throws Exception {
        action.run(); // Warm up
        List<Long> samples = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            long start = System.nanoTime();
            action.run();
            samples.add(Duration.ofNanos(System.nanoTime() - start).toMillis());
        }
        Collections.sort(samples);
        int idx = (int) Math.ceil(0.95 * samples.size()) - 1;
        return samples.get(Math.max(0, Math.min(idx, samples.size() - 1)));
    }

    private OrgSession registerAndCreateOrg(String email, String fullName, String orgName) throws Exception {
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
        UUID orgId = UUID.fromString(objectMapper.readTree(orgRes.getResponse().getContentAsString())
                .get("id").asText());

        MvcResult switchRes = mockMvc.perform(post("/api/v1/auth/switch-organization")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + initialToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("organizationId", orgId.toString()))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode switched = objectMapper.readTree(switchRes.getResponse().getContentAsString());
        return new OrgSession(
                orgId,
                UUID.fromString(switched.get("user").get("userId").asText()),
                switched.get("accessToken").asText());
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

    private record OrgSession(UUID organizationId, UUID userId, String accessToken) {}
}
