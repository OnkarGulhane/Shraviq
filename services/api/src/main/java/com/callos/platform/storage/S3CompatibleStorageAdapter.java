package com.callos.platform.storage;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.config.StorageProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Vendor-portable Cloudflare R2 / S3-compatible private object storage adapter behind
 * {@link StoragePort} using zero-dependency JDK HttpClient and AWS Signature Version 4
 * (ADR-005, TBD-011).
 */
@Component
@ConditionalOnExpression(
        "'r2'.equalsIgnoreCase('${app.storage.provider:local}') or 's3'.equalsIgnoreCase('${app.storage.provider:local}')")
public class S3CompatibleStorageAdapter implements StoragePort {

    private static final Logger log = LoggerFactory.getLogger(S3CompatibleStorageAdapter.class);
    private static final DateTimeFormatter AMZ_DATE_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE_STAMP_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final HexFormat HEX = HexFormat.of();
    private static final byte[] EMPTY_BYTES = new byte[0];

    private final StorageProperties properties;
    private final HttpClient httpClient;
    private final Clock clock;
    private final URI baseEndpointUri;
    private final String basePathPrefix;

    @Autowired
    public S3CompatibleStorageAdapter(StorageProperties properties) {
        this(
                properties,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                Clock.systemUTC());
    }

    S3CompatibleStorageAdapter(StorageProperties properties, HttpClient httpClient, Clock clock) {
        if (properties == null) {
            throw new IllegalStateException("app.storage configuration is required");
        }
        requireNonBlank(properties.endpoint(), "app.storage.endpoint");
        requireNonBlank(properties.bucket(), "app.storage.bucket");
        requireNonBlank(properties.accessKey(), "app.storage.access-key");
        requireNonBlank(properties.secretKey(), "app.storage.secret-key");

        URI parsed = URI.create(properties.endpoint());
        if (parsed.getScheme() == null
                || (!"https".equalsIgnoreCase(parsed.getScheme())
                        && !"http".equalsIgnoreCase(parsed.getScheme()))
                || parsed.getHost() == null
                || parsed.getHost().isBlank()) {
            throw new IllegalStateException(
                    "app.storage.endpoint must be a valid http(s) URL");
        }

        this.properties = properties;
        this.httpClient = httpClient;
        this.clock = clock;
        this.baseEndpointUri = parsed;
        String rawPath = parsed.getRawPath();
        this.basePathPrefix = (rawPath == null || "/".equals(rawPath))
                ? ""
                : rawPath.replaceAll("/+$", "");
    }

    @Override
    public void putObject(String objectKey, byte[] content, String contentType) {
        if (content == null) {
            throw new IllegalArgumentException("Storage object content cannot be null");
        }
        String safeKey = StoragePort.normalizeAndValidateKey(objectKey);
        String effectiveType = (contentType == null || contentType.isBlank())
                ? "application/octet-stream"
                : contentType.trim();

        RequestTarget target = buildTarget(safeKey);
        HttpRequest request = signRequest("PUT", target, content)
                .header("Content-Type", effectiveType)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(content))
                .build();

        HttpResponse<byte[]> response = send(request, "PUT", safeKey);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.error(
                    "Private object upload failed bucket={} key={} status={}",
                    properties.bucket(),
                    safeKey,
                    response.statusCode());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "STORAGE_WRITE_FAILED",
                    "Unable to store artifact in private object storage");
        }
    }

    @Override
    public byte[] getObject(String objectKey) {
        String safeKey = StoragePort.normalizeAndValidateKey(objectKey);
        RequestTarget target = buildTarget(safeKey);
        HttpRequest request = signRequest("GET", target, EMPTY_BYTES)
                .GET()
                .build();

        HttpResponse<byte[]> response = send(request, "GET", safeKey);
        if (response.statusCode() == HttpStatus.NOT_FOUND.value()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "STORAGE_OBJECT_NOT_FOUND",
                    "Requested storage object is unavailable");
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.error(
                    "Private object read failed bucket={} key={} status={}",
                    properties.bucket(),
                    safeKey,
                    response.statusCode());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "STORAGE_READ_FAILED",
                    "Unable to retrieve artifact from private object storage");
        }
        return response.body() != null ? response.body() : EMPTY_BYTES;
    }

    @Override
    public void deleteObject(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        String safeKey = StoragePort.normalizeAndValidateKey(objectKey);
        RequestTarget target = buildTarget(safeKey);
        HttpRequest request = signRequest("DELETE", target, EMPTY_BYTES)
                .DELETE()
                .build();

        HttpResponse<byte[]> response = send(request, "DELETE", safeKey);
        if (response.statusCode() == HttpStatus.NOT_FOUND.value()) {
            return;
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn(
                    "Private object delete failed bucket={} key={} status={}",
                    properties.bucket(),
                    safeKey,
                    response.statusCode());
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "STORAGE_DELETE_FAILED",
                    "Unable to remove artifact from private object storage");
        }
    }

    private HttpResponse<byte[]> send(HttpRequest request, String method, String safeKey) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error(
                    "Private object storage call interrupted method={} key={}",
                    method,
                    safeKey,
                    ex);
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "STORAGE_REQUEST_FAILED",
                    "Private object storage request was interrupted");
        } catch (IOException ex) {
            log.error(
                    "Private object storage IO failure method={} key={}",
                    method,
                    safeKey,
                    ex);
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "STORAGE_REQUEST_FAILED",
                    "Unable to reach private object storage service");
        }
    }

    private HttpRequest.Builder signRequest(
            String method, RequestTarget target, byte[] payload) {
        Instant now = clock.instant();
        String amzDate = AMZ_DATE_FMT.format(now);
        String dateStamp = DATE_STAMP_FMT.format(now);
        String payloadHash = sha256Hex(payload);

        // HttpClient sets the Host header automatically from target.uri(), so we sign "host"
        // canonically without manually setting the restricted Host header on the builder.
        String canonicalHeaders = "host:" + target.hostHeader() + "\n"
                + "x-amz-content-sha256:" + payloadHash + "\n"
                + "x-amz-date:" + amzDate + "\n";
        String signedHeaders = "host;x-amz-content-sha256;x-amz-date";

        String canonicalRequest = method + "\n"
                + target.canonicalPath() + "\n"
                + "\n"
                + canonicalHeaders + "\n"
                + signedHeaders + "\n"
                + payloadHash;

        String credentialScope = dateStamp + "/" + properties.region() + "/s3/aws4_request";
        String stringToSign = "AWS4-HMAC-SHA256\n"
                + amzDate + "\n"
                + credentialScope + "\n"
                + sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));

        byte[] signingKey = deriveSigningKey(properties.secretKey(), dateStamp, properties.region());
        String signature = HEX.formatHex(hmacSha256(signingKey, stringToSign));
        String authorization = "AWS4-HMAC-SHA256 Credential="
                + properties.accessKey()
                + "/"
                + credentialScope
                + ", SignedHeaders="
                + signedHeaders
                + ", Signature="
                + signature;

        return HttpRequest.newBuilder()
                .uri(target.uri())
                .timeout(Duration.ofSeconds(30))
                .header("x-amz-content-sha256", payloadHash)
                .header("x-amz-date", amzDate)
                .header("Authorization", authorization);
    }

    private RequestTarget buildTarget(String safeKey) {
        String encodedBucket = rfc3986EncodeSegment(properties.bucket());
        String encodedKey = encodePathSegments(safeKey);
        int port = baseEndpointUri.getPort();
        String portSuffix = (port > 0) ? (":" + port) : "";

        String targetHost;
        String targetPath;
        if (properties.usePathStyleAccess()) {
            targetHost = baseEndpointUri.getHost() + portSuffix;
            targetPath = basePathPrefix + "/" + encodedBucket + "/" + encodedKey;
        } else {
            targetHost = properties.bucket() + "." + baseEndpointUri.getHost() + portSuffix;
            targetPath = basePathPrefix + "/" + encodedKey;
        }

        URI uri = URI.create(baseEndpointUri.getScheme() + "://" + targetHost + targetPath);
        return new RequestTarget(uri, targetHost, targetPath);
    }

    private static byte[] deriveSigningKey(String secretKey, String dateStamp, String region) {
        byte[] kSecret = ("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8);
        byte[] kDate = hmacSha256(kSecret, dateStamp);
        byte[] kRegion = hmacSha256(kDate, region);
        byte[] kService = hmacSha256(kRegion, "s3");
        return hmacSha256(kService, "aws4_request");
    }

    private static byte[] hmacSha256(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HmacSHA256 calculation failed", ex);
        }
    }

    static String sha256Hex(byte[] input) {
        try {
            return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(input));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String encodePathSegments(String safeKey) {
        String[] parts = safeKey.split("/");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                out.append('/');
            }
            out.append(rfc3986EncodeSegment(parts[i]));
        }
        return out.toString();
    }

    private static String rfc3986EncodeSegment(String input) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(bytes.length);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-'
                    || c == '_'
                    || c == '.'
                    || c == '~') {
                out.append((char) c);
            } else {
                out.append('%');
                out.append(Character.toUpperCase(Character.forDigit((c >> 4) & 0xF, 16)));
                out.append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
            }
        }
        return out.toString();
    }

    private static void requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    propertyName + " is required when app.storage.provider=r2|s3");
        }
    }

    private record RequestTarget(URI uri, String hostHeader, String canonicalPath) {}
}
