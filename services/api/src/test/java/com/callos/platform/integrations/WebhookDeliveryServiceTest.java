package com.callos.platform.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.IntegrationProperties;
import com.callos.platform.integrations.WebhookHttpClientPort.HttpDeliveryResult;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;

class WebhookDeliveryServiceTest {

    @Configuration
    static class WorkerConfig {
        @Bean
        WebhookDeliveryService webhookDeliveryService() {
            return mock(WebhookDeliveryService.class);
        }
    }

    private final IntegrationRepository integrationRepo = mock(IntegrationRepository.class);
    private final WebhookEventRepository eventRepo = mock(WebhookEventRepository.class);
    private final WebhookDeliveryRepository deliveryRepo = mock(WebhookDeliveryRepository.class);
    private final WebhookDeliveryAttemptRepository attemptRepo = mock(WebhookDeliveryAttemptRepository.class);
    private final WebhookHttpClientPort httpClientPort = mock(WebhookHttpClientPort.class);
    private final MembershipRepository membershipRepo = mock(MembershipRepository.class);
    private final OrganizationRepository orgRepo = mock(OrganizationRepository.class);
    private final TenantAccessService accessService = new TenantAccessService(membershipRepo, orgRepo);
    private final AuditService auditService = mock(AuditService.class);
    private final IntegrationProperties properties = IntegrationProperties.defaults();
    private final WebhookSecretCrypto secretCrypto = new WebhookSecretCrypto(properties);
    private final WebhookOutboundDispatcher outboundDispatcher = new WebhookOutboundDispatcher(
            new IntegrationCatalogService(),
            secretCrypto,
            new WebhookSignatureService(),
            httpClientPort,
            new ObjectMapper());
    private final WebhookDeliveryService service = new WebhookDeliveryService(
            integrationRepo,
            eventRepo,
            deliveryRepo,
            attemptRepo,
            properties,
            outboundDispatcher,
            accessService,
            auditService,
            new ObjectMapper());

    private AuthenticatedPrincipal owner(UUID orgId) {
        return new AuthenticatedPrincipal(
                UUID.randomUUID(), "owner@example.com", "Owner", orgId, UUID.randomUUID(),
                OrganizationRole.OWNER, RolePermissionPolicy.capabilitiesFor(OrganizationRole.OWNER),
                null, Set.of());
    }

    @Test
    void enforcesWorkerModeSchedulingIsolation() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(WorkerConfig.class, WebhookWorkerProcessor.class);

        runner.withPropertyValues("app.mode=api")
                .run(ctx -> assertThat(ctx)
                        .doesNotHaveBean(WebhookWorkerProcessor.WebhookSchedulingConfig.class));
        runner.withPropertyValues("app.mode=worker")
                .run(ctx -> assertThat(ctx)
                        .hasSingleBean(WebhookWorkerProcessor.WebhookSchedulingConfig.class));
        runner.withPropertyValues("app.mode=worker", "app.integrations.scheduler-enabled=false")
                .run(ctx -> assertThat(ctx)
                        .doesNotHaveBean(WebhookWorkerProcessor.WebhookSchedulingConfig.class));
    }

    @Test
    void handlesExponentialBackoffDeadLetterTerminal4xxAndTraceableManualReplay() {
        UUID orgId = UUID.randomUUID();
        UUID integrationId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID deliveryId = UUID.randomUUID();

        OrganizationEntity org = new OrganizationEntity(
                orgId, "ORG-WH1", "Webhook Org", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE",
                Instant.now(), Instant.now());
        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org));

        IntegrationEntity integration = new IntegrationEntity(
                integrationId, orgId, "Zoho Flow", IntegrationConnectorType.ZOHO_CRM_FLOW,
                IntegrationStatus.ACTIVE, "https://hooks.zoho.com/flow/test",
                "[\"followup.created\"]", secretCrypto.encrypt("whsec_unit_1234"), "1234",
                null, null, null, "{}", UUID.randomUUID(), Instant.now(), Instant.now());
        WebhookEventEntity event = new WebhookEventEntity(
                eventId, orgId, "followup.created", "2026-12-01", "FollowUp",
                UUID.randomUUID(), UUID.randomUUID(), "{\"eventType\":\"followup.created\"}",
                Instant.now());

        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                deliveryId, orgId, integrationId, eventId, "followup.created",
                WebhookDeliveryStatus.SENDING, 0, 2, Instant.now(), null, Instant.now(), Instant.now());

        when(deliveryRepo.findById(deliveryId)).thenReturn(Optional.of(delivery));
        when(integrationRepo.findByIdAndOrganizationId(integrationId, orgId)).thenReturn(Optional.of(integration));
        when(eventRepo.findByIdAndOrganizationId(eventId, orgId)).thenReturn(Optional.of(event));

        // 1. Transient 503 -> RETRY_SCHEDULED with future nextAttemptAt
        when(httpClientPort.postJson(any(), any(), any())).thenReturn(
                new HttpDeliveryResult(false, 503, 120, "HTTP_5XX", true, "Receiver returned transient HTTP 503"));
        service.processClaimedDelivery(deliveryId);
        assertThat(delivery.getStatus()).isEqualTo(WebhookDeliveryStatus.RETRY_SCHEDULED);
        assertThat(delivery.getAttemptCount()).isEqualTo(1);
        assertThat(delivery.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(20));

        // 2. Exhausted retry -> DEAD_LETTER
        delivery.setStatus(WebhookDeliveryStatus.SENDING);
        service.processClaimedDelivery(deliveryId);
        assertThat(delivery.getStatus()).isEqualTo(WebhookDeliveryStatus.DEAD_LETTER);
        assertThat(delivery.getAttemptCount()).isEqualTo(2);

        // 3. Manual replay preserves dead-letter history and enqueues traced child delivery
        AuthenticatedPrincipal caller = owner(orgId);
        when(deliveryRepo.findByIdAndOrganizationId(deliveryId, orgId)).thenReturn(Optional.of(delivery));
        WebhookDeliveryService.WebhookDeliveryView replayed =
                service.replayDelivery(caller, deliveryId, "127.0.0.1");
        assertThat(replayed.status()).isEqualTo(WebhookDeliveryStatus.QUEUED);
        assertThat(replayed.replayedFromDeliveryId()).isEqualTo(deliveryId);
        assertThat(delivery.getReplayCount()).isEqualTo(1);
        verify(auditService).record(
                eq(orgId),
                eq(caller.userId()),
                eq("owner@example.com"),
                eq("WEBHOOK_DELIVERY_REPLAYED"),
                eq("WebhookDelivery"),
                eq(replayed.id().toString()),
                any(),
                eq("127.0.0.1"));
    }

    @Test
    void rejectsReplayOnPausedIntegrationOrAlreadyDeliveredRecord() {
        UUID orgId = UUID.randomUUID();
        UUID integrationId = UUID.randomUUID();
        UUID deliveryId = UUID.randomUUID();
        AuthenticatedPrincipal caller = owner(orgId);

        WebhookDeliveryEntity delivered = new WebhookDeliveryEntity(
                deliveryId, orgId, integrationId, UUID.randomUUID(), "call.created",
                WebhookDeliveryStatus.DELIVERED, 1, 5, Instant.now(), null, Instant.now(), Instant.now());
        when(deliveryRepo.findByIdAndOrganizationId(deliveryId, orgId)).thenReturn(Optional.of(delivered));

        assertThatThrownBy(() -> service.replayDelivery(caller, deliveryId, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        delivered.setStatus(WebhookDeliveryStatus.FAILED);
        IntegrationEntity paused = new IntegrationEntity(
                integrationId, orgId, "Paused Hook", IntegrationConnectorType.CUSTOM_WEBHOOK,
                IntegrationStatus.PAUSED, "https://hooks.example.com/hook",
                "[\"call.created\"]", secretCrypto.encrypt("whsec_paused"), "used",
                null, null, null, "{}", UUID.randomUUID(), Instant.now(), Instant.now());
        when(integrationRepo.findByIdAndOrganizationId(integrationId, orgId)).thenReturn(Optional.of(paused));

        assertThatThrownBy(() -> service.replayDelivery(caller, deliveryId, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INTEGRATION_NOT_ACTIVE"));
    }
}
