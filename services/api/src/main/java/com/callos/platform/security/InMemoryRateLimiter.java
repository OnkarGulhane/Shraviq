package com.callos.platform.security;

import com.callos.platform.api.v1.error.RateLimitExceededException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Thread-safe sliding-window in-memory rate limiter for single-instance deployment (Phase 2).
 */
@Component
public class InMemoryRateLimiter implements RateLimiterPort {

    private final ConcurrentHashMap<String, Deque<Instant>> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryRateLimiter() {
        this(Clock.systemUTC());
    }

    InMemoryRateLimiter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void assertAllowed(String bucket, String key, int maxRequests, Duration window) {
        String compositeKey = bucket + ":" + key;
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);

        Deque<Instant> timestamps = windows.computeIfAbsent(compositeKey, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                Instant oldest = timestamps.peekFirst();
                long retrySeconds = (oldest == null)
                        ? window.toSeconds()
                        : Math.max(1L, Duration.between(now, oldest.plus(window)).toSeconds() + 1L);
                throw new RateLimitExceededException(retrySeconds);
            }
            timestamps.addLast(now);
        }
    }
}
