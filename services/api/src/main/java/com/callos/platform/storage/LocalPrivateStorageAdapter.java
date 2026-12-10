package com.callos.platform.storage;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.config.StorageProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Development/test private filesystem adapter behind {@link StoragePort}.
 * Enforces canonical path containment so crafted keys can never traverse outside rootDir.
 */
@Component
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "local", matchIfMissing = true)
public class LocalPrivateStorageAdapter implements StoragePort {

    private final Path rootDir;

    @Autowired
    public LocalPrivateStorageAdapter(StorageProperties properties) {
        this(properties.localDir());
    }

    public LocalPrivateStorageAdapter(String configuredDir) {
        if (configuredDir != null && !configuredDir.isBlank()) {
            this.rootDir = Path.of(configuredDir.trim()).toAbsolutePath().normalize();
        } else {
            this.rootDir = Path.of(System.getProperty("java.io.tmpdir"), "callos-private-storage")
                    .toAbsolutePath()
                    .normalize();
        }
    }

    @Override
    public void putObject(String objectKey, byte[] content, String contentType) {
        Path target = resolveSafePath(objectKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to write private storage object", ex);
        }
    }

    @Override
    public byte[] getObject(String objectKey) {
        Path target = resolveSafePath(objectKey);
        if (!Files.exists(target)) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "STORAGE_OBJECT_NOT_FOUND",
                    "Requested storage object is unavailable");
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read private storage object", ex);
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        Path target = resolveSafePath(objectKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ignored) {
            // Best-effort cleanup on expiry.
        }
    }

    private Path resolveSafePath(String objectKey) {
        String safeKey = StoragePort.normalizeAndValidateKey(objectKey);
        Path resolved = rootDir.resolve(safeKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new SecurityException("Path traversal detected in storage objectKey");
        }
        return resolved;
    }
}
