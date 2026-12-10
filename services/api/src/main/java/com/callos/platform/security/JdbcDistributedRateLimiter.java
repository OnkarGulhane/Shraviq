package com.callos.platform.security;

import com.callos.platform.api.v1.error.RateLimitExceededException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Multi-instance distributed rate limiter backed by PostgreSQL row locking on
 * {@code rate_limit_counters} (TBD-010, TBD-018) so stateless API replicas share quotas.
 */
@Component
@ConditionalOnProperty(name = "app.rate-limit.provider", havingValue = "jdbc")
public class JdbcDistributedRateLimiter implements RateLimiterPort {

    private static final int EVICTION_INTERVAL = 256;
    private static final int MAX_BUCKET_KEY_LENGTH = 170;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final AtomicInteger counter = new AtomicInteger(0);

    @Autowired
    public JdbcDistributedRateLimiter(
            JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate) {
        this(jdbcTemplate, transactionTemplate, Clock.systemUTC());
    }

    JdbcDistributedRateLimiter(
            JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Override
    public void assertAllowed(String bucket, String key, int maxRequests, Duration window) {
        String safeKey = normalizeBucketKey(bucket + ":" + key);
        Instant now = clock.instant();

        if ((counter.incrementAndGet() % EVICTION_INTERVAL) == 0) {
            cleanupExpired(now);
        }

        long retryAfter = checkAndConsume(safeKey, now, maxRequests, window);
        if (retryAfter >= 0L) {
            throw new RateLimitExceededException(retryAfter);
        }
    }

    private long checkAndConsume(String bucketKey, Instant now, int maxRequests, Duration window) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return executeInTransaction(bucketKey, now, maxRequests, window);
            } catch (DataIntegrityViolationException race) {
                // Concurrent first-request insert race resolved by retrying under FOR UPDATE.
            }
        }
        return -1L;
    }

    private long executeInTransaction(String bucketKey, Instant now, int maxRequests, Duration window) {
        Long retry = transactionTemplate.execute(status -> {
            List<CounterRow> rows = jdbcTemplate.query(
                    "SELECT request_count, expires_at FROM rate_limit_counters WHERE bucket_key = ? FOR UPDATE",
                    (rs, rowNum) -> new CounterRow(
                            rs.getInt("request_count"),
                            rs.getTimestamp("expires_at").toInstant()),
                    bucketKey);

            Instant nextExpiry = now.plus(window);
            if (rows.isEmpty()) {
                jdbcTemplate.update(
                        "INSERT INTO rate_limit_counters (bucket_key, request_count, window_start, expires_at) VALUES (?, 1, ?, ?)",
                        bucketKey,
                        Timestamp.from(now),
                        Timestamp.from(nextExpiry));
                return -1L;
            }

            CounterRow row = rows.get(0);
            if (!row.expiresAt().isAfter(now)) {
                jdbcTemplate.update(
                        "UPDATE rate_limit_counters SET request_count = 1, window_start = ?, expires_at = ? WHERE bucket_key = ?",
                        Timestamp.from(now),
                        Timestamp.from(nextExpiry),
                        bucketKey);
                return -1L;
            }

            if (row.requestCount() >= maxRequests) {
                return Math.max(1L, Duration.between(now, row.expiresAt()).toSeconds() + 1L);
            }

            jdbcTemplate.update(
                    "UPDATE rate_limit_counters SET request_count = ? WHERE bucket_key = ?",
                    row.requestCount() + 1,
                    bucketKey);
            return -1L;
        });
        return retry == null ? -1L : retry;
    }

    void cleanupExpired(Instant now) {
        jdbcTemplate.update(
                "DELETE FROM rate_limit_counters WHERE expires_at < ?",
                Timestamp.from(now.minusSeconds(300)));
    }

    static String normalizeBucketKey(String raw) {
        if (raw.length() <= MAX_BUCKET_KEY_LENGTH) {
            return raw;
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            String prefix = raw.substring(0, 64);
            return prefix + ":" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            return raw.substring(0, MAX_BUCKET_KEY_LENGTH);
        }
    }

    private record CounterRow(int requestCount, Instant expiresAt) {}
}
