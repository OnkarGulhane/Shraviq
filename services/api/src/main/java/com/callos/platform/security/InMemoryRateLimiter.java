package com.callos.platform.security;

import com.callos.platform.api.v1.error.RateLimitExceededException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Thread-safe sliding-window in-memory rate limiter for single-instance deployment
 * with periodic per-bucket stale window eviction (TBD-010).
 */
@Component
@ConditionalOnProperty(name = "app.rate-limit.provider", havingValue = "memory", matchIfMissing = true)
public class InMemoryRateLimiter implements RateLimiterPort {

    private static final int EVICTION_CHECK_INTERVAL = 256;

    private final ConcurrentHashMap<String, BucketWindow> windows = new ConcurrentHashMap<>();
    private final AtomicInteger operationCount = new AtomicInteger(0);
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

        if ((operationCount.incrementAndGet() % EVICTION_CHECK_INTERVAL) == 0) {
            evictExpiredBuckets(now);
        }

        long[] retryAfterSeconds = new long[] { -1L };
        windows.compute(compositeKey, (ignored, existing) -> {
            BucketWindow entry = (existing == null)
                    ? new BucketWindow(window, new ArrayDeque<>())
                    : existing;
            pruneExpired(entry.timestamps(), cutoff);
            if (entry.timestamps().size() >= maxRequests) {
                Instant oldest = entry.timestamps().peekFirst();
                retryAfterSeconds[0] = (oldest == null)
                        ? window.toSeconds()
                        : Math.max(1L, Duration.between(now, oldest.plus(window)).toSeconds() + 1L);
                return entry;
            }
            entry.timestamps().addLast(now);
            return entry;
        });

        if (retryAfterSeconds[0] >= 0L) {
            throw new RateLimitExceededException(retryAfterSeconds[0]);
        }
    }

    void evictExpiredBuckets(Instant now) {
        for (String compositeKey : windows.keySet()) {
            windows.computeIfPresent(compositeKey, (ignored, entry) -> {
                Instant bucketCutoff = now.minus(entry.window());
                pruneExpired(entry.timestamps(), bucketCutoff);
                return entry.timestamps().isEmpty() ? null : entry;
            });
        }
    }

    int trackedBucketCount() {
        return windows.size();
    }

    private static void pruneExpired(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.pollFirst();
        }
    }

    private record BucketWindow(Duration window, Deque<Instant> timestamps) {}
}
