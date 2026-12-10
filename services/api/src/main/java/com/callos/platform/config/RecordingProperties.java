package com.callos.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strongly typed limits and token TTLs for call recording uploads and playback ({@code app.recordings.*}).
 */
@ConfigurationProperties(prefix = "app.recordings")
public record RecordingProperties(
        long maxFileSizeBytes,
        long uploadSessionTtlSeconds,
        long playbackUrlTtlSeconds) {

    public RecordingProperties {
        maxFileSizeBytes = maxFileSizeBytes <= 0 ? 52_428_800L : maxFileSizeBytes;
        uploadSessionTtlSeconds = uploadSessionTtlSeconds <= 0 ? 900L : uploadSessionTtlSeconds;
        playbackUrlTtlSeconds = playbackUrlTtlSeconds <= 0 ? 300L : playbackUrlTtlSeconds;
    }

    public static RecordingProperties defaults() {
        return new RecordingProperties(52_428_800L, 900L, 300L);
    }
}
