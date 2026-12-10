package com.callos.platform.api.v1;

import com.callos.platform.integrations.IntegrationConnectorType;
import com.callos.platform.integrations.IntegrationService;
import com.callos.platform.integrations.IntegrationService.CatalogAndHealthResponse;
import com.callos.platform.integrations.IntegrationService.CreateIntegrationCommand;
import com.callos.platform.integrations.IntegrationService.CreatedIntegrationView;
import com.callos.platform.integrations.IntegrationService.IntegrationView;
import com.callos.platform.integrations.IntegrationService.TestIntegrationResult;
import com.callos.platform.integrations.IntegrationService.UpdateIntegrationCommand;
import com.callos.platform.integrations.WebhookDeliveryService;
import com.callos.platform.integrations.WebhookDeliveryService.DeliveryDetailView;
import com.callos.platform.integrations.WebhookDeliveryService.DeliveryPageResponse;
import com.callos.platform.integrations.WebhookDeliveryService.WebhookDeliveryView;
import com.callos.platform.integrations.WebhookDeliveryStatus;
import com.callos.platform.integrations.WebhookWorkerProcessor;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import com.callos.platform.security.ClientRequestMetadata;
import com.callos.platform.security.TenantAccessService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin endpoints for signed webhooks, prebuilt CRM connectors (TBD-016), secret rotation,
 * delivery logs, and manual failure replay under {@code /api/v1/integrations} (INT-001..015).
 */
@RestController
@RequestMapping("/api/v1/integrations")
@Tag(name = "Integrations", description = "Webhooks, CRM connectors, delivery logs, and replay controls")
public class IntegrationsController {

    private final IntegrationService integrationService;
    private final WebhookDeliveryService deliveryService;
    private final WebhookWorkerProcessor workerProcessor;
    private final TenantAccessService tenantAccessService;
    private final AuthorizationService authorizationService;

    public IntegrationsController(
            IntegrationService integrationService,
            WebhookDeliveryService deliveryService,
            WebhookWorkerProcessor workerProcessor,
            TenantAccessService tenantAccessService,
            AuthorizationService authorizationService) {
        this.integrationService = integrationService;
        this.deliveryService = deliveryService;
        this.workerProcessor = workerProcessor;
        this.tenantAccessService = tenantAccessService;
        this.authorizationService = authorizationService;
    }

    @GetMapping("/catalog")
    @Operation(summary = "Get integration catalog, canonical R-02 webhook schemas, and 24h health counters")
    public CatalogAndHealthResponse getCatalogAndHealth() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return integrationService.getCatalogAndHealth(principal);
    }

    @GetMapping
    @Operation(summary = "List configured organization integrations with masked credentials (INT-004)")
    public List<IntegrationView> listIntegrations() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return integrationService.listIntegrations(principal);
    }

    @PostMapping
    @Operation(summary = "Create an integration connection; returns plaintext signing secret ONCE (UC-08)")
    public ResponseEntity<CreatedIntegrationView> createIntegration(
            @Valid @RequestBody CreateIntegrationRequest request, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        CreatedIntegrationView created = integrationService.createIntegration(
                principal,
                new CreateIntegrationCommand(
                        request.name(),
                        request.connectorType(),
                        request.endpointUrl(),
                        request.subscribedEvents(),
                        request.authHeaderName(),
                        request.authToken(),
                        request.config()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{integrationId}")
    @Operation(summary = "Update integration URL, events, auth headers, or connector config")
    public IntegrationView updateIntegration(
            @PathVariable("integrationId") UUID integrationId,
            @Valid @RequestBody UpdateIntegrationRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return integrationService.updateIntegration(
                principal,
                integrationId,
                new UpdateIntegrationCommand(
                        request.name(),
                        request.endpointUrl(),
                        request.subscribedEvents(),
                        request.authHeaderName(),
                        request.authToken(),
                        request.config()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/{integrationId}/pause")
    @Operation(summary = "Pause outbound deliveries for an integration (INT-003)")
    public IntegrationView pauseIntegration(
            @PathVariable("integrationId") UUID integrationId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return integrationService.pauseIntegration(
                principal, integrationId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/{integrationId}/resume")
    @Operation(summary = "Resume a paused or failed integration (INT-003)")
    public IntegrationView resumeIntegration(
            @PathVariable("integrationId") UUID integrationId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return integrationService.resumeIntegration(
                principal, integrationId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/{integrationId}/rotate-secret")
    @Operation(summary = "Rotate HMAC signing secret and return new secret ONCE (INT-003, INT-004)")
    public CreatedIntegrationView rotateSecret(
            @PathVariable("integrationId") UUID integrationId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return integrationService.rotateSecret(
                principal, integrationId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/{integrationId}/test")
    @Operation(summary = "Send a signed synthetic test probe to verify endpoint connectivity (INT-003, UC-08)")
    public TestIntegrationResult testIntegration(
            @PathVariable("integrationId") UUID integrationId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return integrationService.testIntegration(
                principal, integrationId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @DeleteMapping("/{integrationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Disconnect an integration cleanly while preserving audit & delivery history")
    public void disconnectIntegration(
            @PathVariable("integrationId") UUID integrationId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        integrationService.disconnectIntegration(
                principal, integrationId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @GetMapping("/deliveries")
    @Operation(summary = "List paginated webhook delivery logs with status and diagnostics (INT-008)")
    public DeliveryPageResponse listDeliveries(
            @RequestParam(name = "integrationId", required = false) UUID integrationId,
            @RequestParam(name = "status", required = false) WebhookDeliveryStatus status,
            @RequestParam(name = "eventType", required = false) String eventType,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return deliveryService.listDeliveries(principal, integrationId, status, eventType, page, size);
    }

    @GetMapping("/deliveries/{deliveryId}")
    @Operation(summary = "Get full delivery details, event payload, and immutable attempt history")
    public DeliveryDetailView getDeliveryDetail(@PathVariable("deliveryId") UUID deliveryId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return deliveryService.getDeliveryDetail(principal, deliveryId);
    }

    @PostMapping("/deliveries/{deliveryId}/replay")
    @Operation(summary = "Replay an eligible FAILED or DEAD_LETTER delivery cleanly (INT-011)")
    public ResponseEntity<WebhookDeliveryView> replayDelivery(
            @PathVariable("deliveryId") UUID deliveryId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        WebhookDeliveryView replayed = deliveryService.replayDelivery(
                principal, deliveryId, ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(replayed);
    }

    @PostMapping("/deliveries/process-pending")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Process queued/due webhook deliveries on demand (Admin / test helper)")
    public void processPendingDeliveries() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        tenantAccessService.resolveCrmScope(principal, Capability.INTEGRATIONS_MANAGE, null);
        workerProcessor.processPendingDeliveries();
    }

    public record CreateIntegrationRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull IntegrationConnectorType connectorType,
            @NotBlank @Size(max = 1024) String endpointUrl,
            @NotEmpty List<String> subscribedEvents,
            @Size(max = 64) String authHeaderName,
            @Size(max = 512) String authToken,
            Map<String, String> config) {}

    public record UpdateIntegrationRequest(
            @Size(max = 120) String name,
            @Size(max = 1024) String endpointUrl,
            List<String> subscribedEvents,
            @Size(max = 64) String authHeaderName,
            @Size(max = 512) String authToken,
            Map<String, String> config) {}
}
