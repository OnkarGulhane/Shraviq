package com.callos.platform.integrations;

import com.callos.platform.api.v1.error.ApiException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Prevents SSRF and DNS-rebinding abuse against localhost, private networks, link-local,
 * CGNAT, obfuscated numeric IPs, and cloud metadata endpoints (INT-013, NFR-SEC-011).
 */
@Component
public class WebhookDestinationValidator {

    private static final int MAX_URL_LENGTH = 1024;
    private static final Pattern STRICT_IPV4_PATTERN =
            Pattern.compile("^(?:0|[1-9]\\d{0,2})(?:\\.(?:0|[1-9]\\d{0,2})){3}$");
    private static final Pattern NUMERIC_OR_HEX_LABEL =
            Pattern.compile("^(?:0x[0-9a-f]+|\\d+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern OCTAL_LEADING_ZERO = Pattern.compile("^0\\d+$");
    private static final List<String> BLOCKED_EXACT_HOSTS = List.of(
            "localhost",
            "localhost.localdomain",
            "metadata.google.internal",
            "metadata.goog",
            "metadata");
    private static final List<String> BLOCKED_SUFFIXES = List.of(
            ".localhost",
            ".local",
            ".internal",
            ".localdomain",
            ".home.arpa");

    @FunctionalInterface
    interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final HostResolver hostResolver;

    @Autowired
    public WebhookDestinationValidator() {
        this(InetAddress::getAllByName);
    }

    WebhookDestinationValidator(HostResolver hostResolver) {
        this.hostResolver = hostResolver;
    }

    public String validateForRegistration(String rawUrl) {
        URI uri = parseHttpsUri(rawUrl);
        String host = normalizeHost(uri.getHost());
        checkHostSyntaxAndLiterals(host);
        checkResolvedIps(host, false);
        return uri.toString();
    }

    public URI validateForDispatch(String endpointUrl) {
        URI uri = parseHttpsUri(endpointUrl);
        String host = normalizeHost(uri.getHost());
        checkHostSyntaxAndLiterals(host);
        checkResolvedIps(host, true);
        return uri;
    }

    private URI parseHttpsUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_URL",
                    "Webhook destination URL is required");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > MAX_URL_LENGTH) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_URL",
                    "Webhook destination URL exceeds maximum length");
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_URL",
                    "Webhook destination URL is not a valid URI");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_URL",
                    "Webhook destination URL must use HTTPS");
        }
        if (uri.getRawUserInfo() != null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_URL",
                    "Webhook destination URL cannot contain embedded credentials");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_URL",
                    "Webhook destination URL must include a valid hostname");
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_URL",
                    "Webhook destination URL port is out of range");
        }
        return uri;
    }

    private void checkHostSyntaxAndLiterals(String host) {
        if (host.isEmpty()) {
            throw blocked("Destination host cannot be empty");
        }
        if (BLOCKED_EXACT_HOSTS.contains(host)) {
            throw blocked("Destination host is blocked for security reasons");
        }
        for (String suffix : BLOCKED_SUFFIXES) {
            if (host.endsWith(suffix)) {
                throw blocked("Internal/local destination suffix is blocked");
            }
        }

        if (isBracketedOrIpv6Host(host)) {
            String stripped = stripZoneIndex(host);
            try {
                InetAddress addr = InetAddress.getByName(stripped);
                if (isForbiddenAddress(addr)) {
                    throw blocked("Destination IPv6 address resolves to a private or reserved network");
                }
                return;
            } catch (UnknownHostException ex) {
                throw blocked("Invalid IPv6 destination address");
            }
        }

        if (STRICT_IPV4_PATTERN.matcher(host).matches()) {
            try {
                InetAddress addr = InetAddress.getByName(host);
                if (isForbiddenAddress(addr)) {
                    throw blocked("Destination IPv4 address belongs to a loopback, private, or metadata range");
                }
                return;
            } catch (UnknownHostException ex) {
                throw blocked("Invalid IPv4 destination address");
            }
        }

        String[] labels = host.split("\\.");
        if (labels.length < 2) {
            throw blocked("Destination must be a public FQDN or public IP address");
        }
        boolean allNumericOrHex = true;
        for (String label : labels) {
            if (label.isEmpty() || OCTAL_LEADING_ZERO.matcher(label).matches()) {
                throw blocked("Obfuscated numeric or octal hostnames are not permitted");
            }
            if (!NUMERIC_OR_HEX_LABEL.matcher(label).matches()) {
                allNumericOrHex = false;
            }
        }
        if (allNumericOrHex) {
            throw blocked("Obfuscated or non-standard numeric IP hostnames are blocked");
        }
    }

    private void checkResolvedIps(String host, boolean requireDnsResolution) {
        if (STRICT_IPV4_PATTERN.matcher(host).matches() || isBracketedOrIpv6Host(host)) {
            return;
        }
        try {
            InetAddress[] addresses = hostResolver.resolve(host);
            if (addresses == null || addresses.length == 0) {
                if (requireDnsResolution) {
                    throw blocked("Destination hostname did not resolve to any IP address");
                }
                return;
            }
            for (InetAddress address : addresses) {
                if (isForbiddenAddress(address)) {
                    throw blocked("Destination hostname resolves to a forbidden private or metadata IP");
                }
            }
        } catch (UnknownHostException ex) {
            if (requireDnsResolution) {
                throw blocked("Destination hostname could not be resolved before dispatch");
            }
        }
    }

    static boolean isForbiddenAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        if (address instanceof Inet4Address ipv4) {
            byte[] b = ipv4.getAddress();
            int b0 = b[0] & 0xFF;
            int b1 = b[1] & 0xFF;
            if (b0 == 0 || b0 == 127 || b0 == 10) {
                return true;
            }
            if (b0 == 100 && (b1 >= 64 && b1 <= 127)) { // CGNAT 100.64.0.0/10
                return true;
            }
            if (b0 == 169 && b1 == 254) { // Link-local / cloud metadata
                return true;
            }
            if (b0 == 172 && (b1 >= 16 && b1 <= 31)) {
                return true;
            }
            if (b0 == 192 && b1 == 168) {
                return true;
            }
            if (b0 == 192 && b1 == 0 && ((b[2] & 0xFF) == 0 || (b[2] & 0xFF) == 2)) {
                return true;
            }
            if (b0 == 198 && (b1 == 18 || b1 == 19)) { // Benchmarking 198.18.0.0/15
                return true;
            }
            return b0 >= 224;
        }
        if (address instanceof Inet6Address ipv6) {
            byte[] b = ipv6.getAddress();
            int b0 = b[0] & 0xFF;
            int b1 = b[1] & 0xFF;
            if ((b0 & 0xFE) == 0xFC) { // Unique local fc00::/7
                return true;
            }
            if (b0 == 0xFE && (b1 & 0xC0) == 0x80) { // Link-local fe80::/10
                return true;
            }
            if (b0 == 0x20 && b1 == 0x02) { // 6to4 potentially encapsulating private IPv4
                return true;
            }
        }
        return false;
    }

    private static String normalizeHost(String rawHost) {
        String h = rawHost.trim().toLowerCase(Locale.ROOT);
        while (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        return h;
    }

    private static boolean isBracketedOrIpv6Host(String normalizedHost) {
        return normalizedHost.contains(":");
    }

    private static String stripZoneIndex(String host) {
        int pct = host.indexOf('%');
        return pct >= 0 ? host.substring(0, pct) : host;
    }

    private static ApiException blocked(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "SSRF_DESTINATION_BLOCKED", message);
    }
}
