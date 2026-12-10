package com.callos.platform.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strongly typed private object storage configuration bound to {@code app.storage.*}
 * for vendor-portable local dev storage and Cloudflare R2 / S3-compatible adapters (ADR-005, TBD-011).
 */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(
        String provider,
        String localDir,
        String endpoint,
        String bucket,
        String region,
        String accessKey,
        String secretKey,
        Boolean pathStyleAccess) {

    public StorageProperties {
        provider = (provider == null || provider.isBlank())
                ? "local"
                : provider.trim().toLowerCase(Locale.ROOT);
        localDir = (localDir == null) ? "" : localDir.trim();
        endpoint = (endpoint == null) ? "" : endpoint.trim();
        bucket = (bucket == null) ? "" : bucket.trim();
        region = (region == null || region.isBlank()) ? "auto" : region.trim();
        accessKey = (accessKey == null) ? "" : accessKey.trim();
        secretKey = (secretKey == null) ? "" : secretKey;
        pathStyleAccess = (pathStyleAccess == null) ? Boolean.TRUE : pathStyleAccess;
    }

    public static StorageProperties defaults() {
        return new StorageProperties("local", "", "", "", "auto", "", "", true);
    }

    public boolean usePathStyleAccess() {
        return Boolean.TRUE.equals(pathStyleAccess);
    }
}
