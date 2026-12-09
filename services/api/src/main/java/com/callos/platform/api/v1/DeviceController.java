package com.callos.platform.api.v1;

import com.callos.platform.device.DeviceService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import com.callos.platform.security.ClientRequestMetadata;
import com.callos.platform.security.DevicePrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Android device enrollment, credential issuance, status, and revocation endpoints under {@code /api/v1/devices}.
 */
@RestController
@RequestMapping("/api/v1/devices")
@Tag(name = "Devices", description = "Android device pairing, diagnostics, and revocation")
public class DeviceController {

    private final DeviceService deviceService;
    private final AuthorizationService authorizationService;

    public DeviceController(DeviceService deviceService, AuthorizationService authorizationService) {
        this.deviceService = deviceService;
        this.authorizationService = authorizationService;
    }

    @PostMapping("/pairing-tokens")
    @Operation(summary = "Generate a short-lived single-use device pairing token")
    public ResponseEntity<DeviceService.PairingTokenView> createPairingToken(
            @RequestBody(required = false) CreatePairingTokenRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        UUID targetUserId = request != null ? request.targetUserId() : null;
        DeviceService.PairingTokenView token = deviceService.createPairingToken(
                principal, targetUserId, ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(token);
    }

    @PostMapping("/pair")
    @Operation(summary = "Exchange a single-use pairing token for revocable device credentials (UC-03)")
    public ResponseEntity<DeviceService.PairDeviceResult> pairDevice(
            @Valid @RequestBody PairDeviceRequest request,
            HttpServletRequest httpRequest) {
        DeviceService.PairDeviceResult paired = deviceService.pairDevice(
                new DeviceService.PairDeviceCommand(
                        request.pairingToken(),
                        request.appDeviceId(),
                        request.model(),
                        request.osVersion(),
                        request.appVersion(),
                        request.recordingCapable(),
                        request.capabilityNotes()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.ok(paired);
    }

    @GetMapping
    @Operation(summary = "List enrolled devices (org-wide for admins, own devices for employees)")
    public List<DeviceService.DeviceView> listDevices() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return deviceService.listDevices(principal);
    }

    @PostMapping("/{deviceId}/revoke")
    @Operation(summary = "Revoke an enrolled device and its credentials immediately (DEV-011, DEV-012)")
    public DeviceService.DeviceView revokeDevice(
            @PathVariable("deviceId") UUID deviceId,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.DEVICES_MANAGE);
        return deviceService.revokeDevice(
                principal, deviceId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/sync-status")
    @Operation(summary = "Report device capabilities and sync error diagnostics from Android client")
    public ResponseEntity<Void> updateSyncStatus(
            @Valid @RequestBody DeviceSyncStatusRequest request) {
        DevicePrincipal device = authorizationService.requireDevice();
        deviceService.updateSyncStatus(
                device,
                request.recordingCapable(),
                request.capabilityNotes(),
                request.appVersion(),
                request.osVersion(),
                request.errorCategory(),
                request.errorMessage());
        return ResponseEntity.noContent().build();
    }

    public record CreatePairingTokenRequest(UUID targetUserId) {}

    public record PairDeviceRequest(
            @NotBlank @Size(max = 128) String pairingToken,
            @NotBlank @Size(min = 4, max = 128) String appDeviceId,
            @NotBlank @Size(max = 120) String model,
            @NotBlank @Size(max = 64) String osVersion,
            @NotBlank @Size(max = 64) String appVersion,
            Boolean recordingCapable,
            @Size(max = 255) String capabilityNotes) {}

    public record DeviceSyncStatusRequest(
            Boolean recordingCapable,
            @Size(max = 255) String capabilityNotes,
            @Size(max = 64) String appVersion,
            @Size(max = 64) String osVersion,
            @Size(max = 64) String errorCategory,
            @Size(max = 255) String errorMessage) {}
}
