package com.callos.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.callos.platform.api.v1.error.RateLimitExceededException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class InMemoryRateLimiterTest {

    @Test
    void enforcesMaxRequestsAndResetsAfterWindowExpires() {
        AtomicReference<Instant> current = new AtomicReference<>(Instant.parse("2026-12-09T10:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("UTC");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return current.get();
            }
        };

        InMemoryRateLimiter limiter = new InMemoryRateLimiter(mutableClock);
        Duration window = Duration.ofMinutes(15);

        limiter.assertAllowed("auth:login", "1.2.3.4", 2, window);
        limiter.assertAllowed("auth:login", "1.2.3.4", 2, window);

        assertThatThrownBy(() -> limiter.assertAllowed("auth:login", "1.2.3.4", 2, window))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(ex -> assertThat(((RateLimitExceededException) ex).getRetryAfterSeconds())
                        .isPositive());

        // Separate key remains unaffected
        limiter.assertAllowed("auth:login", "5.6.7.8", 2, window);

        // Advance past window
        current.set(current.get().plus(Duration.ofMinutes(16)));
        limiter.assertAllowed("auth:login", "1.2.3.4", 2, window);
    }
}
