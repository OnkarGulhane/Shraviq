package com.callos.platform.security;

import java.util.UUID;

/**
 * Authenticated Android device context resolved from revocable {@code DeviceCredential} (DEV-004).
 */
public record DevicePrincipal(
        UUID deviceId,
        UUID organizationId,
        UUID userId,
        String appDeviceId) {}
