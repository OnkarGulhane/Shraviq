package com.callos.platform.api.v1;

import com.callos.platform.organization.OrganizationService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Organization onboarding and settings endpoints under {@code /api/v1/organizations}.
 */
@RestController
@RequestMapping("/api/v1/organizations")
@Tag(name = "Organizations", description = "Organization creation, profile, and settings management")
public class OrganizationController {

    private final OrganizationService organizationService;
    private final AuthorizationService authorizationService;

    public OrganizationController(
            OrganizationService organizationService, AuthorizationService authorizationService) {
        this.organizationService = organizationService;
        this.authorizationService = authorizationService;
    }

    @PostMapping
    @Operation(summary = "Create a new organization and assign creator as Owner (UC-01)")
    public ResponseEntity<OrganizationService.OrganizationView> createOrganization(
            @Valid @RequestBody CreateOrganizationRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireAuthenticated();
        OrganizationService.OrganizationView created = organizationService.createOrganization(
                principal,
                new OrganizationService.CreateOrganizationCommand(
                        request.name(),
                        request.industry(),
                        request.teamSize(),
                        request.website(),
                        request.taxId(),
                        request.addressLine(),
                        request.city(),
                        request.state(),
                        request.country(),
                        request.postalCode(),
                        request.timezone(),
                        request.locale(),
                        request.currency(),
                        request.workingStartTime(),
                        request.workingEndTime(),
                        request.breakDurationMinutes(),
                        request.phoneMaskingEnabled(),
                        request.recordingEnabled(),
                        request.recordingConsentNotice(),
                        request.recordingStorageQuotaBytes(),
                        request.recordingRetentionDays()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/current")
    @Operation(summary = "Get active organization profile and settings")
    public OrganizationService.OrganizationView getCurrentOrganization() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return organizationService.getCurrentOrganization(principal);
    }

    @PatchMapping("/current")
    @Operation(summary = "Update active organization profile, timezone, working hours, or masking")
    public OrganizationService.OrganizationView updateCurrentOrganization(
            @Valid @RequestBody UpdateOrganizationRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal =
                authorizationService.requireCapability(Capability.SETTINGS_MANAGE);
        return organizationService.updateCurrentOrganization(
                principal,
                new OrganizationService.UpdateOrganizationCommand(
                        request.organizationCode(),
                        request.name(),
                        request.industry(),
                        request.teamSize(),
                        request.website(),
                        request.taxId(),
                        request.addressLine(),
                        request.city(),
                        request.state(),
                        request.country(),
                        request.postalCode(),
                        request.timezone(),
                        request.locale(),
                        request.currency(),
                        request.workingStartTime(),
                        request.workingEndTime(),
                        request.breakDurationMinutes(),
                        request.phoneMaskingEnabled(),
                        request.recordingEnabled(),
                        request.recordingConsentNotice(),
                        request.recordingStorageQuotaBytes(),
                        request.recordingRetentionDays()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    public record CreateOrganizationRequest(
            @NotBlank @Size(min = 2, max = 160) String name,
            @Size(max = 100) String industry,
            @Size(max = 50) String teamSize,
            @Size(max = 255) String website,
            @Size(max = 32) String taxId,
            @Size(max = 255) String addressLine,
            @Size(max = 100) String city,
            @Size(max = 100) String state,
            @Size(max = 100) String country,
            @Size(max = 20) String postalCode,
            @Size(max = 64) String timezone,
            @Size(max = 20) String locale,
            @Size(max = 3) String currency,
            LocalTime workingStartTime,
            LocalTime workingEndTime,
            Integer breakDurationMinutes,
            Boolean phoneMaskingEnabled,
            Boolean recordingEnabled,
            @Size(max = 500) String recordingConsentNotice,
            Long recordingStorageQuotaBytes,
            Integer recordingRetentionDays) {}

    public record UpdateOrganizationRequest(
            @Size(max = 32) String organizationCode,
            @Size(min = 2, max = 160) String name,
            @Size(max = 100) String industry,
            @Size(max = 50) String teamSize,
            @Size(max = 255) String website,
            @Size(max = 32) String taxId,
            @Size(max = 255) String addressLine,
            @Size(max = 100) String city,
            @Size(max = 100) String state,
            @Size(max = 100) String country,
            @Size(max = 20) String postalCode,
            @Size(max = 64) String timezone,
            @Size(max = 20) String locale,
            @Size(max = 3) String currency,
            LocalTime workingStartTime,
            LocalTime workingEndTime,
            Integer breakDurationMinutes,
            Boolean phoneMaskingEnabled,
            Boolean recordingEnabled,
            @Size(max = 500) String recordingConsentNotice,
            Long recordingStorageQuotaBytes,
            Integer recordingRetentionDays) {}
}
