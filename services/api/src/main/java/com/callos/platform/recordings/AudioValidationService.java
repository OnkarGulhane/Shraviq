package com.callos.platform.recordings;

import com.callos.platform.api.v1.error.ApiException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Validates audio MIME types, extensions, size bounds, SHA-256 digests, and binary
 * container magic-byte signatures to reject disguised non-audio uploads (REC-002, REC-006).
 */
@Component
public class AudioValidationService {

    private static final Pattern SHA256_HEX_PATTERN = Pattern.compile("^[0-9a-f]{64}$");
    private static final HexFormat HEX = HexFormat.of();

    private static final Map<String, String> MIME_ALIASES = Map.ofEntries(
            Map.entry("audio/wav", "audio/wav"),
            Map.entry("audio/x-wav", "audio/wav"),
            Map.entry("audio/wave", "audio/wav"),
            Map.entry("audio/mpeg", "audio/mpeg"),
            Map.entry("audio/mp3", "audio/mpeg"),
            Map.entry("audio/mp4", "audio/mp4"),
            Map.entry("audio/m4a", "audio/m4a"),
            Map.entry("audio/x-m4a", "audio/m4a"),
            Map.entry("audio/ogg", "audio/ogg"),
            Map.entry("application/ogg", "audio/ogg"),
            Map.entry("audio/webm", "audio/webm"),
            Map.entry("audio/aac", "audio/aac"));

    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("wav", "mp3", "mp4", "m4a", "ogg", "oga", "webm", "aac");

    public String normalizeAndValidateContentType(String declaredContentType, String filename) {
        if (declaredContentType == null || declaredContentType.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_AUDIO_TYPE", "Audio content type is required");
        }
        String baseType = declaredContentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        String canonical = MIME_ALIASES.get(baseType);
        if (canonical == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_AUDIO_TYPE",
                    "Unsupported audio MIME type: " + baseType);
        }
        String ext = extractExtension(filename);
        if (ext.isEmpty() || !ALLOWED_EXTENSIONS.contains(ext)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_AUDIO_EXTENSION",
                    "Audio filename must use a supported audio extension (.wav, .mp3, .m4a, .mp4, .ogg, .webm, .aac)");
        }
        return canonical;
    }

    public String normalizeAndValidateSha256(String checksumSha256) {
        if (checksumSha256 == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_CHECKSUM", "SHA-256 checksum is required");
        }
        String normalized = checksumSha256.trim().toLowerCase(Locale.ROOT);
        if (!SHA256_HEX_PATTERN.matcher(normalized).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CHECKSUM",
                    "Checksum must be a 64-character hexadecimal SHA-256 digest");
        }
        return normalized;
    }

    public String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_FILENAME", "Audio filename is required");
        }
        String cleaned = originalFilename.trim().replaceAll(".*[\\\\/]", "");
        if (cleaned.isBlank() || cleaned.length() > 255) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_FILENAME", "Audio filename is invalid");
        }
        return cleaned;
    }

    public void validateDuration(Integer durationSeconds) {
        if (durationSeconds != null && (durationSeconds < 0 || durationSeconds > 86_400)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AUDIO_DURATION",
                    "Recording duration must be between 0 and 86400 seconds");
        }
    }

    public void validateUploadedPayload(
            byte[] content,
            String canonicalContentType,
            long expectedSizeBytes,
            String expectedSha256Hex) {
        if (content == null || content.length == 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "EMPTY_AUDIO_FILE", "Uploaded audio payload cannot be empty");
        }
        if (content.length != expectedSizeBytes) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "AUDIO_SIZE_MISMATCH",
                    "Uploaded payload size does not match declared session size");
        }
        if (!matchesSignature(content, canonicalContentType)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_AUDIO_SIGNATURE",
                    "File binary header does not match declared audio format " + canonicalContentType);
        }
        String actualHash = computeSha256Hex(content);
        if (!actualHash.equals(expectedSha256Hex)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "AUDIO_CHECKSUM_MISMATCH",
                    "Uploaded audio SHA-256 checksum verification failed");
        }
    }

    public static String computeSha256Hex(byte[] bytes) {
        try {
            return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static boolean matchesSignature(byte[] b, String contentType) {
        return switch (contentType) {
            case "audio/wav" ->
                    b.length >= 12
                            && b[0] == 'R'
                            && b[1] == 'I'
                            && b[2] == 'F'
                            && b[3] == 'F'
                            && b[8] == 'W'
                            && b[9] == 'A'
                            && b[10] == 'V'
                            && b[11] == 'E';
            case "audio/mpeg" ->
                    (b.length >= 3 && b[0] == 'I' && b[1] == 'D' && b[2] == '3')
                            || (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xE0) == 0xE0);
            case "audio/mp4", "audio/m4a" ->
                    b.length >= 8
                            && b[4] == 'f'
                            && b[5] == 't'
                            && b[6] == 'y'
                            && b[7] == 'p';
            case "audio/ogg" ->
                    b.length >= 4 && b[0] == 'O' && b[1] == 'g' && b[2] == 'g' && b[3] == 'S';
            case "audio/webm" ->
                    b.length >= 4
                            && (b[0] & 0xFF) == 0x1A
                            && (b[1] & 0xFF) == 0x45
                            && (b[2] & 0xFF) == 0xDF
                            && (b[3] & 0xFF) == 0xA3;
            case "audio/aac" ->
                    b.length >= 2 && (b[0] & 0xFF) == 0xFF && ((b[1] & 0xF6) == 0xF0);
            default -> false;
        };
    }

    private static String extractExtension(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
    }
}
