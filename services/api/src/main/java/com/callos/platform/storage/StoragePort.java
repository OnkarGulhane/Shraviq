package com.callos.platform.storage;

/**
 * Vendor-portable private object storage abstraction (ADR-005, REC-003, EXP-004).
 * Phase 5 uses local private directory isolation in dev/test; Phase 6 drops in Cloudflare R2/S3.
 */
public interface StoragePort {

    void putObject(String objectKey, byte[] content, String contentType);

    byte[] getObject(String objectKey);

    void deleteObject(String objectKey);
}
