package com.callos.platform.organization;

import com.callos.platform.api.v1.error.ApiException;
import java.net.URI;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Validates organization profile, tax ID, URL, timezone, and working-hour semantics (SET-002, SET-008).
 */
@Component
public class OrganizationSettingsValidator {

    private static final Pattern GSTIN_PATTERN =
            Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");
    private static final Pattern POSTAL_CODE_PATTERN =
            Pattern.compile("^[A-Za-z0-9 -]{3,12}$");
    private static final Pattern CURRENCY_PATTERN =
            Pattern.compile("^[A-Z]{3}$");

    public void validateTimezone(String timezone) {
        if (timezone == null || timezone.isBlank() || !ZoneId.getAvailableZoneIds().contains(timezone.trim())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TIMEZONE",
                    "Timezone must be a valid IANA timezone identifier");
        }
    }

    public String normalizeAndValidateWebsite(String website) {
        if (website == null || website.isBlank()) {
            return null;
        }
        String trimmed = website.trim();
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((!scheme.equals("http") && !scheme.equals("https"))
                    || uri.getHost() == null
                    || uri.getHost().isBlank()) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_WEBSITE",
                        "Website must be a valid http or https URL");
            }
            return trimmed;
        } catch (IllegalArgumentException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBSITE",
                    "Website must be a valid http or https URL");
        }
    }

    public String normalizeAndValidateGstin(String taxId) {
        if (taxId == null || taxId.isBlank()) {
            return null;
        }
        String normalized = taxId.trim().toUpperCase(Locale.ROOT);
        if (!GSTIN_PATTERN.matcher(normalized).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TAX_ID",
                    "GSTIN / tax ID format is invalid");
        }
        return normalized;
    }

    public String normalizeAndValidatePostalCode(String postalCode) {
        if (postalCode == null || postalCode.isBlank()) {
            return null;
        }
        String trimmed = postalCode.trim();
        if (!POSTAL_CODE_PATTERN.matcher(trimmed).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_POSTAL_CODE",
                    "Postal code must be 3 to 12 alphanumeric characters");
        }
        return trimmed;
    }

    public String normalizeAndValidateCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            return "INR";
        }
        String upper = currency.trim().toUpperCase(Locale.ROOT);
        if (!CURRENCY_PATTERN.matcher(upper).matches()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENCY",
                    "Currency must be a 3-letter ISO 4217 code");
        }
        return upper;
    }

    public void validateWorkingHours(LocalTime start, LocalTime end, int breakDurationMinutes) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WORKING_HOURS",
                    "Working end time must be after working start time");
        }
        long shiftMinutes = Duration.between(start, end).toMinutes();
        if (breakDurationMinutes < 0 || breakDurationMinutes >= shiftMinutes || breakDurationMinutes > 480) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BREAK_DURATION",
                    "Break duration must be non-negative and shorter than the working shift");
        }
    }

    public String validateAndNormalizeConsentNotice(String notice) {
        if (notice == null || notice.isBlank() || notice.trim().length() > 500) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_RECORDING_CONSENT_NOTICE",
                    "Recording consent notice must be between 1 and 500 characters");
        }
        return notice.trim();
    }

    public void validateRecordingQuotaAndRetention(long quotaBytes, int retentionDays) {
        if (quotaBytes < 1_048_576L || quotaBytes > 1_099_511_627_776L) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_RECORDING_QUOTA",
                    "Recording storage quota must be between 1 MB and 1 TB");
        }
        if (retentionDays < 1 || retentionDays > 3650) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_RECORDING_RETENTION",
                    "Recording retention days must be between 1 and 3650");
        }
    }
}
