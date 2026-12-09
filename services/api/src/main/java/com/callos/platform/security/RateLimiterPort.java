package com.callos.platform.security;

import java.time.Duration;

/**
 * Abstraction for request rate limiting (AUTH-006, API-008) so implementations can swap
 * cleanly from in-memory to Redis without modifying domain services.
 */
public interface RateLimiterPort {

    void assertAllowed(String bucket, String key, int maxRequests, Duration window);
}
