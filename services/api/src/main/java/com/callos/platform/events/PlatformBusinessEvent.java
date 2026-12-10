package com.callos.platform.events;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Canonical versioned business event emitted transactionally by domain services (R-02, INT-005).
 */
public record PlatformBusinessEvent(
        UUID organizationId,
        String eventType,
        String entityType,
        UUID entityId,
        UUID actorUserId,
        Map<String, Object> data,
        Instant occurredAt) {

    public PlatformBusinessEvent {
        data = data == null ? Map.of() : Map.copyOf(data);
        occurredAt = occurredAt == null ? Instant.now() : occurredAt;
    }
}
