package com.callos.platform.integrations;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.IntegrationProperties;
import com.callos.platform.events.PlatformBusinessEvent;
import com.callos.platform.integrations.WebhookHttpClientPort.HttpDeliveryResult;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists durable webhook outbox events, claims due deliveries with {@code FOR UPDATE SKIP LOCKED},
 * executes bounded exponential-backoff retries with jitter, records immutable attempt history,
 * and allows manual replay without erasing previous failures (INT-005..011, SRS §10.3).
 */
@Service
public class WebhookDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryService.class);
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<Map<String, Object>> OBJECT_MAP_TYPE = new TypeReference<>() {};
    private static final Set<WebhookDeliveryStatus> REPLAYABLE_STATUSES = Set.of(
            WebhookDeliveryStatus.FAILED,
            WebhookDeliveryStatus.DEAD_LETTER);

    private final IntegrationRepository integrationRepository;
    private final WebhookEventRepository eventRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookDeliveryAttemptRepository attemptRepository;
    private final IntegrationProperties properties;
    private final WebhookOutboundDispatcher outboundDispatcher;
    private final TenantAccessService tenantAccessService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public WebhookDeliveryService(
            IntegrationRepository integrationRepository,
            WebhookEventRepository eventRepository,
            WebhookDeliveryRepository deliveryRepository,
            WebhookDeliveryAttemptRepository attemptRepository,
            IntegrationProperties properties,
            WebhookOutboundDispatcher outboundDispatcher,
            TenantAccessService tenantAccessService,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this.integrationRepository = integrationRepository;
        this.eventRepository = eventRepository;
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.properties = properties;
        this.outboundDispatcher = outboundDispatcher;
        this.tenantAccessService = tenantAccessService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void recordBusinessEventAndEnqueueDeliveries(PlatformBusinessEvent event) {
        if (event == null
                || event.organizationId() == null
                || !IntegrationCatalogService.CANONICAL_EVENT_TYPES.contains(event.eventType())) {
            return;
        }
        List<IntegrationEntity> activeIntegrations = integrationRepository.findByOrganizationIdAndStatus(
                event.organizationId(), IntegrationStatus.ACTIVE);
        if (activeIntegrations.isEmpty()) {
            return;
        }

        List<IntegrationEntity> matching = activeIntegrations.stream()
                .filter(integration -> isSubscribed(integration, event.eventType()))
                .toList();
        if (matching.isEmpty()) {
            return;
        }

        UUID eventId = UUID.randomUUID();
        Instant now = event.occurredAt() != null ? event.occurredAt() : Instant.now();

        Map<String, Object> envelope = new java.util.LinkedHashMap<>();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", event.eventType());
        envelope.put("schemaVersion", properties.schemaVersion());
        envelope.put("occurredAt", now.toString());
        envelope.put("organizationId", event.organizationId().toString());
        envelope.put("entityType", event.entityType());
        envelope.put("entityId", event.entityId() != null ? event.entityId().toString() : null);
        envelope.put("actorUserId", event.actorUserId() != null ? event.actorUserId().toString() : null);
        envelope.put("data", event.data());

        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(envelope);
        } catch (Exception ex) {
            log.warn("Failed serializing webhook event payload type={}", event.eventType(), ex);
            return;
        }

        WebhookEventEntity savedEvent = eventRepository.save(new WebhookEventEntity(
                eventId,
                event.organizationId(),
                event.eventType(),
                properties.schemaVersion(),
                event.entityType(),
                event.entityId(),
                event.actorUserId(),
                payloadJson,
                now));

        List<WebhookDeliveryEntity> queued = new ArrayList<>(matching.size());
        for (IntegrationEntity integration : matching) {
            queued.add(new WebhookDeliveryEntity(
                    UUID.randomUUID(),
                    event.organizationId(),
                    integration.getId(),
                    savedEvent.getId(),
                    event.eventType(),
                    WebhookDeliveryStatus.QUEUED,
                    0,
                    properties.maxRetryAttempts(),
                    now,
                    null,
                    now,
                    now));
        }
        deliveryRepository.saveAll(queued);
    }

    @Transactional
    public List<UUID> claimDueDeliveryIds(int batchSize) {
        Instant now = Instant.now();
        List<WebhookDeliveryEntity> claimed = deliveryRepository.lockDueDeliveries(now, batchSize);
        List<UUID> ids = new ArrayList<>(claimed.size());
        for (WebhookDeliveryEntity delivery : claimed) {
            delivery.setStatus(WebhookDeliveryStatus.SENDING);
            delivery.setUpdatedAt(now);
            ids.add(delivery.getId());
        }
        if (!claimed.isEmpty()) {
            deliveryRepository.saveAll(claimed);
        }
        return ids;
    }

    @Transactional
    public void processClaimedDelivery(UUID deliveryId) {
        WebhookDeliveryEntity delivery = deliveryRepository.findById(deliveryId).orElse(null);
        if (delivery == null || delivery.getStatus() != WebhookDeliveryStatus.SENDING) {
            return;
        }
        IntegrationEntity integration = integrationRepository
                .findByIdAndOrganizationId(delivery.getIntegrationId(), delivery.getOrganizationId())
                .orElse(null);
        WebhookEventEntity event = eventRepository
                .findByIdAndOrganizationId(delivery.getWebhookEventId(), delivery.getOrganizationId())
                .orElse(null);

        Instant now = Instant.now();
        if (integration == null
                || event == null
                || integration.getStatus() == IntegrationStatus.PAUSED
                || integration.getStatus() == IntegrationStatus.DISCONNECTED) {
            markTerminalFailure(
                    delivery,
                    null,
                    0,
                    "INTEGRATION_PAUSED",
                    "Integration is paused or disconnected",
                    now);
            return;
        }

        Map<String, Object> envelope = deserializeEnvelope(event.getPayloadJson());
        HttpDeliveryResult result = outboundDispatcher.dispatch(
                integration,
                event.getId(),
                event.getEventType(),
                event.getSchemaVersion(),
                delivery.getId(),
                envelope);

        int attemptNumber = delivery.getAttemptCount() + 1;
        boolean isReplayAttempt = delivery.getReplayedFromDeliveryId() != null;

        attemptRepository.save(new WebhookDeliveryAttemptEntity(
                UUID.randomUUID(),
                delivery.getOrganizationId(),
                delivery.getId(),
                attemptNumber,
                isReplayAttempt,
                result.httpStatus(),
                result.latencyMs(),
                result.responseCategory(),
                truncate(result.safeDiagnostic(), 255),
                now));

        delivery.setAttemptCount(attemptNumber);
        delivery.setLastAttemptAt(now);
        delivery.setLastHttpStatus(result.httpStatus());
        delivery.setLastLatencyMs(result.latencyMs());
        delivery.setResponseCategory(result.responseCategory());
        delivery.setUpdatedAt(now);

        if (result.success()) {
            delivery.setStatus(WebhookDeliveryStatus.DELIVERED);
            delivery.setSafeErrorMessage(null);
            delivery.setDeliveredAt(now);
            integration.setLastDeliveryAt(now);
            integration.setLastDeliveryStatus("DELIVERED");
        } else {
            delivery.setSafeErrorMessage(truncate(result.safeDiagnostic(), 255));
            integration.setLastDeliveryAt(now);
            if (result.retryable() && attemptNumber < delivery.getMaxAttempts()) {
                delivery.setStatus(WebhookDeliveryStatus.RETRY_SCHEDULED);
                delivery.setNextAttemptAt(computeNextRetryTime(now, attemptNumber));
                integration.setLastDeliveryStatus("RETRY_SCHEDULED");
            } else if (result.retryable()) {
                delivery.setStatus(WebhookDeliveryStatus.DEAD_LETTER);
                integration.setLastDeliveryStatus("DEAD_LETTER");
            } else {
                delivery.setStatus(WebhookDeliveryStatus.FAILED);
                integration.setLastDeliveryStatus("FAILED");
            }
        }
        integration.setUpdatedAt(now);
        integrationRepository.save(integration);
        deliveryRepository.save(delivery);
    }

    @Transactional(readOnly = true)
    public DeliveryPageResponse listDeliveries(
            AuthenticatedPrincipal principal,
            UUID integrationId,
            WebhookDeliveryStatus status,
            String eventType,
            int page,
            int size) {
        tenantAccessService.resolveCrmScope(principal, Capability.INTEGRATIONS_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        int boundedPage = Math.max(0, page);
        int boundedSize = Math.min(Math.max(1, size), 100);

        Specification<WebhookDeliveryEntity> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));
            if (integrationId != null) {
                predicates.add(cb.equal(root.get("integrationId"), integrationId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (eventType != null && !eventType.isBlank()) {
                predicates.add(cb.equal(root.get("eventType"), eventType.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<WebhookDeliveryEntity> result = deliveryRepository.findAll(
                spec, PageRequest.of(boundedPage, boundedSize, Sort.by(Sort.Direction.DESC, "createdAt")));
        List<WebhookDeliveryEntity> rows = result.getContent();
        Map<UUID, IntegrationEntity> integrationsById = integrationRepository
                .findByOrganizationIdOrderByCreatedAtDesc(orgId).stream()
                .collect(Collectors.toMap(IntegrationEntity::getId, i -> i));

        List<WebhookDeliveryView> views = rows.stream()
                .map(d -> toSummaryView(d, integrationsById.get(d.getIntegrationId())))
                .toList();

        return new DeliveryPageResponse(
                views, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public DeliveryDetailView getDeliveryDetail(AuthenticatedPrincipal principal, UUID deliveryId) {
        tenantAccessService.resolveCrmScope(principal, Capability.INTEGRATIONS_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        WebhookDeliveryEntity delivery = deliveryRepository
                .findByIdAndOrganizationId(deliveryId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "DELIVERY_NOT_FOUND", "Webhook delivery not found"));
        IntegrationEntity integration = integrationRepository
                .findByIdAndOrganizationId(delivery.getIntegrationId(), orgId)
                .orElse(null);
        WebhookEventEntity event = eventRepository
                .findByIdAndOrganizationId(delivery.getWebhookEventId(), orgId)
                .orElse(null);
        List<DeliveryAttemptView> attempts = attemptRepository
                .findByOrganizationIdAndDeliveryIdOrderByAttemptedAtDesc(orgId, deliveryId).stream()
                .map(a -> new DeliveryAttemptView(
                        a.getId(),
                        a.getAttemptNumber(),
                        a.isReplay(),
                        a.getHttpStatus(),
                        a.getLatencyMs(),
                        a.getResponseCategory(),
                        a.getSafeDiagnostic(),
                        a.getAttemptedAt()))
                .toList();

        return new DeliveryDetailView(
                toSummaryView(delivery, integration),
                event != null ? event.getSchemaVersion() : properties.schemaVersion(),
                event != null ? event.getPayloadJson() : "{}",
                attempts);
    }

    /**
     * Manual replay creates a new traceable queued delivery pointing back to the failed original,
     * preserving the original failure record and attempt history intact (INT-011, SRS §10.3).
     */
    @Transactional
    public WebhookDeliveryView replayDelivery(
            AuthenticatedPrincipal principal, UUID deliveryId, String ipAddress) {
        tenantAccessService.resolveCrmScope(principal, Capability.INTEGRATIONS_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        WebhookDeliveryEntity original = deliveryRepository
                .findByIdAndOrganizationId(deliveryId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "DELIVERY_NOT_FOUND", "Webhook delivery not found"));

        if (!REPLAYABLE_STATUSES.contains(original.getStatus())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DELIVERY_NOT_REPLAYABLE",
                    "Only FAILED or DEAD_LETTER deliveries can be replayed");
        }
        IntegrationEntity integration = integrationRepository
                .findByIdAndOrganizationId(original.getIntegrationId(), orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "INTEGRATION_NOT_FOUND", "Integration not found"));
        if (integration.getStatus() != IntegrationStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INTEGRATION_NOT_ACTIVE",
                    "Resume or reconnect the integration before replaying failed deliveries");
        }

        Instant now = Instant.now();
        original.setReplayCount(original.getReplayCount() + 1);
        original.setUpdatedAt(now);
        deliveryRepository.save(original);

        WebhookDeliveryEntity replayed = new WebhookDeliveryEntity(
                UUID.randomUUID(),
                orgId,
                integration.getId(),
                original.getWebhookEventId(),
                original.getEventType(),
                WebhookDeliveryStatus.QUEUED,
                0,
                properties.maxRetryAttempts(),
                now,
                original.getId(),
                now,
                now);
        deliveryRepository.save(replayed);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "WEBHOOK_DELIVERY_REPLAYED",
                "WebhookDelivery",
                replayed.getId().toString(),
                Map.of(
                        "originalDeliveryId", original.getId().toString(),
                        "eventType", original.getEventType()),
                ipAddress);

        return toSummaryView(replayed, integration);
    }

    private void markTerminalFailure(
            WebhookDeliveryEntity delivery,
            Integer httpStatus,
            int latencyMs,
            String category,
            String message,
            Instant now) {
        int nextAttempt = delivery.getAttemptCount() + 1;
        attemptRepository.save(new WebhookDeliveryAttemptEntity(
                UUID.randomUUID(),
                delivery.getOrganizationId(),
                delivery.getId(),
                nextAttempt,
                delivery.getReplayedFromDeliveryId() != null,
                httpStatus,
                latencyMs,
                category,
                truncate(message, 255),
                now));
        delivery.setAttemptCount(nextAttempt);
        delivery.setLastAttemptAt(now);
        delivery.setLastHttpStatus(httpStatus);
        delivery.setLastLatencyMs(latencyMs);
        delivery.setResponseCategory(category);
        delivery.setSafeErrorMessage(truncate(message, 255));
        delivery.setStatus(WebhookDeliveryStatus.FAILED);
        delivery.setUpdatedAt(now);
        deliveryRepository.save(delivery);
    }

    private Instant computeNextRetryTime(Instant now, int completedAttempt) {
        long base = properties.baseBackoffSeconds();
        long delay = Math.min(3600L, base * (1L << Math.min(completedAttempt - 1, 6)));
        long jitterMax = Math.max(2L, delay / 6L);
        long jitter = ThreadLocalRandom.current().nextLong(0, jitterMax);
        return now.plusSeconds(delay + jitter);
    }

    private boolean isSubscribed(IntegrationEntity integration, String eventType) {
        String raw = integration.getSubscribedEventsJson();
        if (raw == null || raw.isBlank()) {
            return false;
        }
        try {
            List<String> events = objectMapper.readValue(raw, STRING_LIST_TYPE);
            return events.contains(eventType);
        } catch (Exception ex) {
            return false;
        }
    }

    private Map<String, Object> deserializeEnvelope(String payloadJson) {
        try {
            return objectMapper.readValue(payloadJson, OBJECT_MAP_TYPE);
        } catch (Exception ex) {
            return new HashMap<>();
        }
    }

    private WebhookDeliveryView toSummaryView(
            WebhookDeliveryEntity d, IntegrationEntity integration) {
        return new WebhookDeliveryView(
                d.getId(),
                d.getIntegrationId(),
                integration != null ? integration.getName() : "Removed integration",
                integration != null ? integration.getConnectorType() : IntegrationConnectorType.CUSTOM_WEBHOOK,
                d.getWebhookEventId(),
                d.getEventType(),
                d.getStatus(),
                d.getAttemptCount(),
                d.getMaxAttempts(),
                d.getNextAttemptAt(),
                d.getLastAttemptAt(),
                d.getLastHttpStatus(),
                d.getLastLatencyMs(),
                d.getResponseCategory(),
                d.getSafeErrorMessage(),
                d.getReplayedFromDeliveryId(),
                d.getReplayCount(),
                d.getDeliveredAt(),
                d.getCreatedAt(),
                d.getUpdatedAt());
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) return null;
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    public record WebhookDeliveryView(
            UUID id,
            UUID integrationId,
            String integrationName,
            IntegrationConnectorType connectorType,
            UUID webhookEventId,
            String eventType,
            WebhookDeliveryStatus status,
            int attemptCount,
            int maxAttempts,
            Instant nextAttemptAt,
            Instant lastAttemptAt,
            Integer lastHttpStatus,
            Integer lastLatencyMs,
            String responseCategory,
            String safeErrorMessage,
            UUID replayedFromDeliveryId,
            int replayCount,
            Instant deliveredAt,
            Instant createdAt,
            Instant updatedAt) {}

    public record DeliveryPageResponse(
            List<WebhookDeliveryView> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}

    public record DeliveryAttemptView(
            UUID id,
            int attemptNumber,
            boolean replay,
            Integer httpStatus,
            Integer latencyMs,
            String responseCategory,
            String safeDiagnostic,
            Instant attemptedAt) {}

    public record DeliveryDetailView(
            WebhookDeliveryView delivery,
            String schemaVersion,
            String payloadJson,
            List<DeliveryAttemptView> attempts) {}
}
