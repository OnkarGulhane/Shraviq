package com.callos.platform.events;

import java.util.UUID;

/**
 * Decoupled backend entitlement gate enforced by domain services (Member, Recording, Transcription)
 * without introducing circular Spring dependencies against {@code com.callos.platform.billing} (BILL-002).
 */
public interface EntitlementChecker {

    void assertSeatAvailable(UUID organizationId);

    void assertStorageAvailable(UUID organizationId, long incomingBytes);

    void assertTranscriptionMinutesAvailable(UUID organizationId, Integer durationSeconds);

    static EntitlementChecker noop() {
        return new EntitlementChecker() {
            @Override
            public void assertSeatAvailable(UUID organizationId) {}

            @Override
            public void assertStorageAvailable(UUID organizationId, long incomingBytes) {}

            @Override
            public void assertTranscriptionMinutesAvailable(
                    UUID organizationId, Integer durationSeconds) {}
        };
    }
}
