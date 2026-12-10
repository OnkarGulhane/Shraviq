package com.callos.platform.integrations;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.IntegrationProperties;
import com.callos.platform.integrations.IntegrationCatalogService.CatalogEntry;
import com.callos.platform.integrations.IntegrationCatalogService.EventDescriptor;
import com.callos.platform.integrations.WebhookHttpClientPort.HttpDeliveryResult;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin lifecycle management for integrations, encrypted signing secrets, test probes,
 * pause/resume/disconnect actions, and health metrics (INT-001..004, INT-012..014, UC-08).
 */
@Service
public class IntegrationService {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<Map<String, String>> STRING_MAP_TYPE = new TypeReference<>() {};

    private final IntegrationRepository integrationRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final IntegrationProperties properties;
    private final IntegrationCatalogService catalogService;
    private final WebhookDestinationValidator destinationValidator;
    private final WebhookSecretCrypto secretCrypto;
    private final WebhookOutboundDispatcher outboundDispatcher;
    private final TenantAccessService tenantAccessService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public IntegrationService(
            IntegrationRepository integrationRepository,
            WebhookDeliveryRepository deliveryRepository,
            IntegrationProperties properties,
            IntegrationCatalogService catalogService,
            WebhookDestinationValidator destinationValidator,
            WebhookSecretCrypto secretCrypto,
            WebhookOutboundDispatcher outboundDispatcher,
            TenantAccessService tenantAccessService,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this.integrationRepository = integrationRepository;
        this.deliveryRepository = deliveryRepository;
        this.properties = properties;
        this.catalogService = catalogService;
        this.destinationValidator = destinationValidator;
        this.secretCrypto = secretCrypto;
        this.outboundDispatcher = outboundDispatcher;
        this.tenantAccessService = tenantAccessService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public CatalogAndHealthResponse getCatalogAndHealth(AuthenticatedPrincipal principal) {
        requireAdminAccess(principal);
        UUID orgId = principal.activeOrganizationId();
        return new CatalogAndHealthResponse(
                computeHealthCounters(orgId),
                catalogService.listCatalog(),
                catalogService.listSupportedEvents(),
                properties.schemaVersion(),
                catalogService.verificationGuideMarkdown());
    }

    @Transactional(readOnly = true)
    public List<IntegrationView> listIntegrations(AuthenticatedPrincipal principal) {
        requireAdminAccess(principal);
        return integrationRepository.findByOrganizationIdOrderByCreatedAtDesc(principal.activeOrganizationId())
                .stream()
                .map(this::toMaskedView)
                .toList();
    }

    @Transactional
    public CreatedIntegrationView createIntegration(
            AuthenticatedPrincipal principal, CreateIntegrationCommand cmd, String ipAddress) {
        requireAdminAccess(principal);
        UUID orgId = principal.activeOrganizationId();
        String name = requireNonBlankTrimmed(cmd.name(), 120, "Integration name is required");
        if (cmd.connectorType() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CONNECTOR_TYPE", "Connector type is required");
        }
        String validatedUrl = destinationValidator.validateForRegistration(cmd.endpointUrl());
        List<String> events = validateSubscribedEvents(cmd.subscribedEvents());

        String rawSecret = secretCrypto.generateSigningSecret();
        String secretCipher = secretCrypto.encrypt(rawSecret);
        String secretLast4 = WebhookSecretCrypto.extractLast4(rawSecret);

        String authHeader = sanitizeAuthHeaderName(cmd.authHeaderName());
        String authToken = trimToNull(cmd.authToken());
        if (authToken != null && authHeader == null) {
            authHeader = "Authorization";
        }
        String authTokenCipher = authToken != null ? secretCrypto.encrypt(authToken) : null;
        String authTokenLast4 = authToken != null ? WebhookSecretCrypto.extractLast4(authToken) : null;

        Instant now = Instant.now();
        IntegrationEntity entity = new IntegrationEntity(
                UUID.randomUUID(),
                orgId,
                name,
                cmd.connectorType(),
                IntegrationStatus.ACTIVE,
                validatedUrl,
                writeJson(events),
                secretCipher,
                secretLast4,
                authHeader,
                authTokenCipher,
                authTokenLast4,
                writeJson(cmd.config() == null ? Map.of() : sanitizeConfigMap(cmd.config())),
                principal.userId(),
                now,
                now);
        integrationRepository.save(entity);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "INTEGRATION_CREATED",
                "Integration",
                entity.getId().toString(),
                Map.of(
                        "connectorType", entity.getConnectorType().name(),
                        "eventCount", events.size()),
                ipAddress);

        return new CreatedIntegrationView(toMaskedView(entity), rawSecret);
    }

    @Transactional
    public IntegrationView updateIntegration(
            AuthenticatedPrincipal principal,
            UUID integrationId,
            UpdateIntegrationCommand cmd,
            String ipAddress) {
        IntegrationEntity entity = loadOwnedIntegration(principal, integrationId);
        if (entity.getStatus() == IntegrationStatus.DISCONNECTED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INTEGRATION_DISCONNECTED",
                    "Disconnected integrations cannot be modified");
        }

        if (cmd.name() != null && !cmd.name().isBlank()) {
            entity.setName(requireNonBlankTrimmed(cmd.name(), 120, "Integration name is required"));
        }
        if (cmd.endpointUrl() != null && !cmd.endpointUrl().isBlank()) {
            entity.setEndpointUrl(destinationValidator.validateForRegistration(cmd.endpointUrl()));
        }
        if (cmd.subscribedEvents() != null) {
            entity.setSubscribedEventsJson(writeJson(validateSubscribedEvents(cmd.subscribedEvents())));
        }
        if (cmd.config() != null) {
            entity.setConfigJson(writeJson(sanitizeConfigMap(cmd.config())));
        }
        if (cmd.authHeaderName() != null) {
            entity.setAuthHeaderName(sanitizeAuthHeaderName(cmd.authHeaderName()));
        }
        if (cmd.authToken() != null && !cmd.authToken().isBlank()) {
            String tok = cmd.authToken().trim();
            if (entity.getAuthHeaderName() == null || entity.getAuthHeaderName().isBlank()) {
                entity.setAuthHeaderName("Authorization");
            }
            entity.setAuthTokenCiphertext(secretCrypto.encrypt(tok));
            entity.setAuthTokenLast4(WebhookSecretCrypto.extractLast4(tok));
        }
        entity.setUpdatedAt(Instant.now());
        integrationRepository.save(entity);

        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "INTEGRATION_UPDATED",
                "Integration",
                integrationId.toString(),
                Map.of("connectorType", entity.getConnectorType().name()),
                ipAddress);
        return toMaskedView(entity);
    }

    @Transactional
    public IntegrationView pauseIntegration(
            AuthenticatedPrincipal principal, UUID integrationId, String ipAddress) {
        IntegrationEntity entity = loadOwnedIntegration(principal, integrationId);
        if (entity.getStatus() == IntegrationStatus.DISCONNECTED) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "INTEGRATION_DISCONNECTED", "Integration is already disconnected");
        }
        entity.setStatus(IntegrationStatus.PAUSED);
        entity.setUpdatedAt(Instant.now());
        integrationRepository.save(entity);

        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "INTEGRATION_PAUSED",
                "Integration",
                integrationId.toString(),
                Map.of(),
                ipAddress);
        return toMaskedView(entity);
    }

    @Transactional
    public IntegrationView resumeIntegration(
            AuthenticatedPrincipal principal, UUID integrationId, String ipAddress) {
        IntegrationEntity entity = loadOwnedIntegration(principal, integrationId);
        if (entity.getStatus() == IntegrationStatus.DISCONNECTED) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "INTEGRATION_DISCONNECTED", "Disconnected integrations cannot resume");
        }
        destinationValidator.validateForRegistration(entity.getEndpointUrl());
        entity.setStatus(IntegrationStatus.ACTIVE);
        entity.setUpdatedAt(Instant.now());
        integrationRepository.save(entity);

        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "INTEGRATION_RESUMED",
                "Integration",
                integrationId.toString(),
                Map.of(),
                ipAddress);
        return toMaskedView(entity);
    }

    @Transactional
    public CreatedIntegrationView rotateSecret(
            AuthenticatedPrincipal principal, UUID integrationId, String ipAddress) {
        IntegrationEntity entity = loadOwnedIntegration(principal, integrationId);
        if (entity.getStatus() == IntegrationStatus.DISCONNECTED) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "INTEGRATION_DISCONNECTED", "Cannot rotate secret on disconnected integration");
        }
        String newSecret = secretCrypto.generateSigningSecret();
        entity.setSecretCiphertext(secretCrypto.encrypt(newSecret));
        entity.setSecretLast4(WebhookSecretCrypto.extractLast4(newSecret));
        entity.setUpdatedAt(Instant.now());
        integrationRepository.save(entity);

        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "INTEGRATION_SECRET_ROTATED",
                "Integration",
                integrationId.toString(),
                Map.of("secretLast4", entity.getSecretLast4()),
                ipAddress);
        return new CreatedIntegrationView(toMaskedView(entity), newSecret);
    }

    @Transactional
    public TestIntegrationResult testIntegration(
            AuthenticatedPrincipal principal, UUID integrationId, String ipAddress) {
        IntegrationEntity entity = loadOwnedIntegration(principal, integrationId);
        if (entity.getStatus() == IntegrationStatus.DISCONNECTED) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "INTEGRATION_DISCONNECTED", "Cannot test disconnected integration");
        }
        destinationValidator.validateForRegistration(entity.getEndpointUrl());

        UUID probeEventId = UUID.randomUUID();
        Instant now = Instant.now();
        Map<String, Object> probePayload = new LinkedHashMap<>();
        probePayload.put("eventId", probeEventId.toString());
        probePayload.put("eventType", "integration.test");
        probePayload.put("schemaVersion", properties.schemaVersion());
        probePayload.put("occurredAt", now.toString());
        probePayload.put("organizationId", entity.getOrganizationId().toString());
        probePayload.put("entityType", "Integration");
        probePayload.put("entityId", entity.getId().toString());
        probePayload.put("data", Map.of("probe", true, "integrationName", entity.getName()));

        HttpDeliveryResult result = outboundDispatcher.dispatch(
                entity,
                probeEventId,
                "integration.test",
                properties.schemaVersion(),
                null,
                probePayload);

        entity.setLastTestedAt(now);
        entity.setLastTestStatus(result.success() ? "SUCCESS" : "FAILED");
        entity.setLastTestMessage(truncate(result.safeDiagnostic(), 255));
        if (result.success() && entity.getStatus() == IntegrationStatus.FAILED) {
            entity.setStatus(IntegrationStatus.ACTIVE);
        } else if (!result.success() && "SSRF_BLOCKED".equals(result.responseCategory())) {
            entity.setStatus(IntegrationStatus.FAILED);
        }
        entity.setUpdatedAt(now);
        integrationRepository.save(entity);

        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "INTEGRATION_TESTED",
                "Integration",
                integrationId.toString(),
                Map.of(
                        "success", result.success(),
                        "responseCategory", result.responseCategory()),
                ipAddress);

        return new TestIntegrationResult(
                toMaskedView(entity),
                result.success(),
                result.httpStatus(),
                result.latencyMs(),
                result.responseCategory(),
                result.safeDiagnostic());
    }

    @Transactional
    public void disconnectIntegration(
            AuthenticatedPrincipal principal, UUID integrationId, String ipAddress) {
        IntegrationEntity entity = loadOwnedIntegration(principal, integrationId);
        if (entity.getStatus() == IntegrationStatus.DISCONNECTED) {
            return;
        }
        entity.setStatus(IntegrationStatus.DISCONNECTED);
        entity.setUpdatedAt(Instant.now());
        integrationRepository.save(entity);

        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "INTEGRATION_DISCONNECTED",
                "Integration",
                integrationId.toString(),
                Map.of("connectorType", entity.getConnectorType().name()),
                ipAddress);
    }

    private HealthCounters computeHealthCounters(UUID orgId) {
        Instant since24h = Instant.now().minus(24, ChronoUnit.HOURS);
        long activeConnections = integrationRepository.countByOrganizationIdAndStatus(
                orgId, IntegrationStatus.ACTIVE);
        long pausedConnections = integrationRepository.countByOrganizationIdAndStatus(
                orgId, IntegrationStatus.PAUSED);
        long delivered24h = deliveryRepository.countByOrganizationIdAndStatusAndCreatedAtAfter(
                orgId, WebhookDeliveryStatus.DELIVERED, since24h);
        long failed24h = deliveryRepository.countByOrganizationIdAndStatusInAndCreatedAtAfter(
                orgId,
                Set.of(WebhookDeliveryStatus.FAILED, WebhookDeliveryStatus.DEAD_LETTER),
                since24h);
        long inQueue = deliveryRepository.countByOrganizationIdAndStatusIn(
                orgId,
                Set.of(
                        WebhookDeliveryStatus.QUEUED,
                        WebhookDeliveryStatus.SENDING,
                        WebhookDeliveryStatus.RETRY_SCHEDULED));
        return new HealthCounters(activeConnections, pausedConnections, delivered24h, failed24h, inQueue);
    }

    private void requireAdminAccess(AuthenticatedPrincipal principal) {
        tenantAccessService.resolveCrmScope(principal, Capability.INTEGRATIONS_MANAGE, null);
        tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
    }

    private IntegrationEntity loadOwnedIntegration(AuthenticatedPrincipal principal, UUID integrationId) {
        requireAdminAccess(principal);
        return integrationRepository
                .findByIdAndOrganizationId(integrationId, principal.activeOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "INTEGRATION_NOT_FOUND", "Integration not found"));
    }

    private List<String> validateSubscribedEvents(List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "SUBSCRIBED_EVENTS_REQUIRED",
                    "Select at least one canonical webhook event");
        }
        List<String> normalized = requested.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "SUBSCRIBED_EVENTS_REQUIRED",
                    "Select at least one canonical webhook event");
        }
        for (String eventType : normalized) {
            if (!IntegrationCatalogService.CANONICAL_EVENT_TYPES.contains(eventType)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "UNSUPPORTED_WEBHOOK_EVENT",
                        "Unsupported webhook event type: " + eventType);
            }
        }
        return normalized;
    }

    private static Map<String, String> sanitizeConfigMap(Map<String, String> raw) {
        Map<String, String> clean = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if (k != null && !k.isBlank() && v != null && clean.size() < 20) {
                clean.put(truncate(k.trim(), 64), truncate(v.trim(), 200));
            }
        });
        return clean;
    }

    private static String sanitizeAuthHeaderName(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        if (trimmed.length() > 64 || !trimmed.matches("^[A-Za-z0-9-]+$")) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_AUTH_HEADER", "Auth header name contains invalid characters");
        }
        if (trimmed.toLowerCase(Locale.ROOT).startsWith("x-callos-")) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_AUTH_HEADER", "Auth header cannot override X-CallOS-* headers");
        }
        return trimmed;
    }

    private IntegrationView toMaskedView(IntegrationEntity entity) {
        return new IntegrationView(
                entity.getId(),
                entity.getName(),
                entity.getConnectorType(),
                entity.getStatus(),
                entity.getEndpointUrl(),
                readStringList(entity.getSubscribedEventsJson()),
                WebhookSecretCrypto.maskLast4(entity.getSecretLast4()),
                entity.getAuthHeaderName(),
                WebhookSecretCrypto.maskLast4(entity.getAuthTokenLast4()),
                readStringMap(entity.getConfigJson()),
                entity.getLastTestedAt(),
                entity.getLastTestStatus(),
                entity.getLastTestMessage(),
                entity.getLastDeliveryAt(),
                entity.getLastDeliveryStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to serialize integration metadata", ex);
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, STRING_LIST_TYPE);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private Map<String, String> readStringMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, STRING_MAP_TYPE);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private static String requireNonBlankTrimmed(String val, int maxLen, String message) {
        String trimmed = trimToNull(val);
        if (trimmed == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message);
        }
        return truncate(trimmed, maxLen);
    }

    private static String trimToNull(String val) {
        if (val == null) return null;
        String t = val.trim();
        return t.isEmpty() ? null : t;
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) return null;
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    public record CreateIntegrationCommand(
            String name,
            IntegrationConnectorType connectorType,
            String endpointUrl,
            List<String> subscribedEvents,
            String authHeaderName,
            String authToken,
            Map<String, String> config) {}

    public record UpdateIntegrationCommand(
            String name,
            String endpointUrl,
            List<String> subscribedEvents,
            String authHeaderName,
            String authToken,
            Map<String, String> config) {}

    public record HealthCounters(
            long activeConnections,
            long pausedConnections,
            long deliveredLast24h,
            long failedLast24h,
            long inQueueCount) {}

    public record CatalogAndHealthResponse(
            HealthCounters health,
            List<CatalogEntry> catalog,
            List<EventDescriptor> supportedEvents,
            String schemaVersion,
            String verificationGuideMarkdown) {}

    public record IntegrationView(
            UUID id,
            String name,
            IntegrationConnectorType connectorType,
            IntegrationStatus status,
            String endpointUrl,
            List<String> subscribedEvents,
            String signingSecretMasked,
            String authHeaderName,
            String authTokenMasked,
            Map<String, String> config,
            Instant lastTestedAt,
            String lastTestStatus,
            String lastTestMessage,
            Instant lastDeliveryAt,
            String lastDeliveryStatus,
            Instant createdAt,
            Instant updatedAt) {}

    public record CreatedIntegrationView(
            IntegrationView integration,
            String signingSecret) {}

    public record TestIntegrationResult(
            IntegrationView integration,
            boolean success,
            Integer httpStatus,
            int latencyMs,
            String responseCategory,
            String safeDiagnostic) {}
}
