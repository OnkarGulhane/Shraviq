package com.callos.platform.storage;

/**
 * Vendor-portable private object storage abstraction (ADR-005, REC-003, EXP-004).
 * Uses local private directory isolation in {@code local}/{@code test} modes and
 * Cloudflare R2 / S3-compatible storage when {@code app.storage.provider=r2|s3}.
 */
public interface StoragePort {

    void putObject(String objectKey, byte[] content, String contentType);

    byte[] getObject(String objectKey);

    void deleteObject(String objectKey);

    /**
     * Normalizes and validates object keys across storage adapters to block null bytes,
     * backslashes, leading/trailing slashes, empty segments, and dot-segment traversal.
     */
    static String normalizeAndValidateKey(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException("Storage objectKey cannot be blank");
        }
        String trimmed = objectKey.trim();
        if (trimmed.indexOf('\0') >= 0
                || trimmed.indexOf('\\') >= 0
                || trimmed.startsWith("/")
                || trimmed.endsWith("/")) {
            throw new SecurityException("Unsafe path detected in storage objectKey");
        }
        String[] segments = trimmed.split("/", -1);
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new SecurityException("Path traversal detected in storage objectKey");
            }
        }
        return trimmed;
    }
}
