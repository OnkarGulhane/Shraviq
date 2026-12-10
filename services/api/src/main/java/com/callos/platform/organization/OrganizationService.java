package com.callos.platform.organization;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages organization creation, profile retrieval, and settings updates (ORG-001..004, SET-001..008).
 */
@Service
public class OrganizationService {

    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final OrganizationRepository organizationRepository;
    private final MembershipRepository membershipRepository;
    private final OrganizationSettingsValidator validator;
    private final AuditService auditService;

    public OrganizationService(
            OrganizationRepository organizationRepository,
            MembershipRepository membershipRepository,
            OrganizationSettingsValidator validator,
            AuditService auditService) {
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
        this.validator = validator;
        this.auditService = auditService;
    }

    @Transactional
    public OrganizationView createOrganization(
            AuthenticatedPrincipal principal, CreateOrganizationCommand cmd, String ipAddress) {
        String timezone = (cmd.timezone() == null || cmd.timezone().isBlank())
                ? "Asia/Kolkata"
                : cmd.timezone().trim();
        validator.validateTimezone(timezone);

        String currency = validator.normalizeAndValidateCurrency(cmd.currency());
        String website = validator.normalizeAndValidateWebsite(cmd.website());
        String taxId = validator.normalizeAndValidateGstin(cmd.taxId());
        String postalCode = validator.normalizeAndValidatePostalCode(cmd.postalCode());

        LocalTime startTime = cmd.workingStartTime() != null ? cmd.workingStartTime() : LocalTime.of(9, 30);
        LocalTime endTime = cmd.workingEndTime() != null ? cmd.workingEndTime() : LocalTime.of(18, 30);
        int breakMinutes = cmd.breakDurationMinutes() != null ? cmd.breakDurationMinutes() : 60;
        validator.validateWorkingHours(startTime, endTime, breakMinutes);

        Instant now = Instant.now();
        String orgCode = generateUniqueCode();
        OrganizationEntity org = new OrganizationEntity(
                UUID.randomUUID(),
                orgCode,
                cmd.name().trim(),
                timezone,
                (cmd.locale() == null || cmd.locale().isBlank()) ? "en-IN" : cmd.locale().trim(),
                currency,
                startTime,
                endTime,
                breakMinutes,
                Boolean.TRUE.equals(cmd.phoneMaskingEnabled()),
                "ACTIVE",
                now,
                now);
        org.setIndustry(trimToNull(cmd.industry()));
        org.setTeamSize(trimToNull(cmd.teamSize()));
        org.setWebsite(website);
        org.setTaxId(taxId);
        org.setAddressLine(trimToNull(cmd.addressLine()));
        org.setCity(trimToNull(cmd.city()));
        org.setState(trimToNull(cmd.state()));
        org.setCountry(trimToNull(cmd.country()));
        org.setPostalCode(postalCode);
        if (cmd.recordingEnabled() != null) {
            org.setRecordingEnabled(cmd.recordingEnabled());
        }
        if (cmd.recordingConsentNotice() != null) {
            org.setRecordingConsentNotice(
                    validator.validateAndNormalizeConsentNotice(cmd.recordingConsentNotice()));
        }
        if (cmd.recordingStorageQuotaBytes() != null || cmd.recordingRetentionDays() != null) {
            long q = cmd.recordingStorageQuotaBytes() != null
                    ? cmd.recordingStorageQuotaBytes()
                    : org.getRecordingStorageQuotaBytes();
            int r = cmd.recordingRetentionDays() != null
                    ? cmd.recordingRetentionDays()
                    : org.getRecordingRetentionDays();
            validator.validateRecordingQuotaAndRetention(q, r);
            org.setRecordingStorageQuotaBytes(q);
            org.setRecordingRetentionDays(r);
        }
        organizationRepository.save(org);

        MembershipEntity ownerMembership = new MembershipEntity(
                UUID.randomUUID(),
                org.getId(),
                principal.userId(),
                OrganizationRole.OWNER,
                null,
                "ACTIVE",
                0L,
                now,
                now);
        membershipRepository.save(ownerMembership);

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "ORG_CREATED",
                "Organization",
                org.getId().toString(),
                Map.of("organizationCode", orgCode, "timezone", timezone),
                ipAddress);

        return toView(org);
    }

    @Transactional(readOnly = true)
    public OrganizationView getCurrentOrganization(AuthenticatedPrincipal principal) {
        OrganizationEntity org = organizationRepository
                .findById(principal.activeOrganizationId())
                .filter(OrganizationEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "ORGANIZATION_NOT_FOUND", "Organization not found"));
        return toView(org);
    }

    @Transactional
    public OrganizationView updateCurrentOrganization(
            AuthenticatedPrincipal principal, UpdateOrganizationCommand cmd, String ipAddress) {
        OrganizationEntity org = organizationRepository
                .findById(principal.activeOrganizationId())
                .filter(OrganizationEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "ORGANIZATION_NOT_FOUND", "Organization not found"));

        if (cmd.organizationCode() != null
                && !cmd.organizationCode().isBlank()
                && !cmd.organizationCode().trim().equals(org.getOrganizationCode())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "ORGANIZATION_CODE_IMMUTABLE",
                    "Organization code is immutable after creation");
        }

        List<String> updatedFields = new ArrayList<>();

        if (cmd.name() != null && !cmd.name().isBlank()) {
            org.setName(cmd.name().trim());
            updatedFields.add("name");
        }
        if (cmd.industry() != null) {
            org.setIndustry(trimToNull(cmd.industry()));
            updatedFields.add("industry");
        }
        if (cmd.teamSize() != null) {
            org.setTeamSize(trimToNull(cmd.teamSize()));
            updatedFields.add("teamSize");
        }
        if (cmd.website() != null) {
            org.setWebsite(validator.normalizeAndValidateWebsite(cmd.website()));
            updatedFields.add("website");
        }
        if (cmd.taxId() != null) {
            org.setTaxId(validator.normalizeAndValidateGstin(cmd.taxId()));
            updatedFields.add("taxId");
        }
        if (cmd.addressLine() != null) {
            org.setAddressLine(trimToNull(cmd.addressLine()));
            updatedFields.add("addressLine");
        }
        if (cmd.city() != null) {
            org.setCity(trimToNull(cmd.city()));
            updatedFields.add("city");
        }
        if (cmd.state() != null) {
            org.setState(trimToNull(cmd.state()));
            updatedFields.add("state");
        }
        if (cmd.country() != null) {
            org.setCountry(trimToNull(cmd.country()));
            updatedFields.add("country");
        }
        if (cmd.postalCode() != null) {
            org.setPostalCode(validator.normalizeAndValidatePostalCode(cmd.postalCode()));
            updatedFields.add("postalCode");
        }
        if (cmd.timezone() != null) {
            validator.validateTimezone(cmd.timezone());
            org.setTimezone(cmd.timezone().trim());
            updatedFields.add("timezone");
        }
        if (cmd.locale() != null && !cmd.locale().isBlank()) {
            org.setLocale(cmd.locale().trim());
            updatedFields.add("locale");
        }
        if (cmd.currency() != null) {
            org.setCurrency(validator.normalizeAndValidateCurrency(cmd.currency()));
            updatedFields.add("currency");
        }

        LocalTime nextStart = cmd.workingStartTime() != null
                ? cmd.workingStartTime()
                : org.getWorkingStartTime();
        LocalTime nextEnd = cmd.workingEndTime() != null
                ? cmd.workingEndTime()
                : org.getWorkingEndTime();
        int nextBreak = cmd.breakDurationMinutes() != null
                ? cmd.breakDurationMinutes()
                : org.getBreakDurationMinutes();

        if (cmd.workingStartTime() != null
                || cmd.workingEndTime() != null
                || cmd.breakDurationMinutes() != null) {
            validator.validateWorkingHours(nextStart, nextEnd, nextBreak);
            org.setWorkingStartTime(nextStart);
            org.setWorkingEndTime(nextEnd);
            org.setBreakDurationMinutes(nextBreak);
            updatedFields.add("workingHours");
        }

        if (cmd.phoneMaskingEnabled() != null) {
            org.setPhoneMaskingEnabled(cmd.phoneMaskingEnabled());
            updatedFields.add("phoneMaskingEnabled");
        }

        if (cmd.recordingEnabled() != null) {
            org.setRecordingEnabled(cmd.recordingEnabled());
            updatedFields.add("recordingEnabled");
        }

        if (cmd.recordingConsentNotice() != null) {
            org.setRecordingConsentNotice(
                    validator.validateAndNormalizeConsentNotice(cmd.recordingConsentNotice()));
            updatedFields.add("recordingConsentNotice");
        }

        long nextQuota = cmd.recordingStorageQuotaBytes() != null
                ? cmd.recordingStorageQuotaBytes()
                : org.getRecordingStorageQuotaBytes();
        int nextRetention = cmd.recordingRetentionDays() != null
                ? cmd.recordingRetentionDays()
                : org.getRecordingRetentionDays();
        if (cmd.recordingStorageQuotaBytes() != null || cmd.recordingRetentionDays() != null) {
            validator.validateRecordingQuotaAndRetention(nextQuota, nextRetention);
            org.setRecordingStorageQuotaBytes(nextQuota);
            org.setRecordingRetentionDays(nextRetention);
            updatedFields.add("recordingPolicy");
        }

        org.setUpdatedAt(Instant.now());
        organizationRepository.save(org);

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "ORG_SETTINGS_UPDATED",
                "Organization",
                org.getId().toString(),
                Map.of("updatedFields", updatedFields),
                ipAddress);

        return toView(org);
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder code = new StringBuilder("ORG-");
            for (int i = 0; i < 6; i++) {
                code.append(CODE_ALPHABET.charAt(SECURE_RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            String candidate = code.toString();
            if (!organizationRepository.existsByOrganizationCode(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate unique organization code");
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static OrganizationView toView(OrganizationEntity org) {
        return new OrganizationView(
                org.getId(),
                org.getOrganizationCode(),
                org.getName(),
                org.getIndustry(),
                org.getTeamSize(),
                org.getWebsite(),
                org.getTaxId(),
                org.getAddressLine(),
                org.getCity(),
                org.getState(),
                org.getCountry(),
                org.getPostalCode(),
                org.getTimezone(),
                org.getLocale(),
                org.getCurrency(),
                org.getWorkingStartTime(),
                org.getWorkingEndTime(),
                org.getBreakDurationMinutes(),
                org.isPhoneMaskingEnabled(),
                org.isRecordingEnabled(),
                org.getRecordingConsentNotice(),
                org.getRecordingStorageQuotaBytes(),
                org.getRecordingRetentionDays(),
                org.getStatus(),
                org.getCreatedAt(),
                org.getUpdatedAt());
    }

    public record CreateOrganizationCommand(
            String name,
            String industry,
            String teamSize,
            String website,
            String taxId,
            String addressLine,
            String city,
            String state,
            String country,
            String postalCode,
            String timezone,
            String locale,
            String currency,
            LocalTime workingStartTime,
            LocalTime workingEndTime,
            Integer breakDurationMinutes,
            Boolean phoneMaskingEnabled,
            Boolean recordingEnabled,
            String recordingConsentNotice,
            Long recordingStorageQuotaBytes,
            Integer recordingRetentionDays) {}

    public record UpdateOrganizationCommand(
            String organizationCode,
            String name,
            String industry,
            String teamSize,
            String website,
            String taxId,
            String addressLine,
            String city,
            String state,
            String country,
            String postalCode,
            String timezone,
            String locale,
            String currency,
            LocalTime workingStartTime,
            LocalTime workingEndTime,
            Integer breakDurationMinutes,
            Boolean phoneMaskingEnabled,
            Boolean recordingEnabled,
            String recordingConsentNotice,
            Long recordingStorageQuotaBytes,
            Integer recordingRetentionDays) {}

    public record OrganizationView(
            UUID id,
            String organizationCode,
            String name,
            String industry,
            String teamSize,
            String website,
            String taxId,
            String addressLine,
            String city,
            String state,
            String country,
            String postalCode,
            String timezone,
            String locale,
            String currency,
            LocalTime workingStartTime,
            LocalTime workingEndTime,
            int breakDurationMinutes,
            boolean phoneMaskingEnabled,
            boolean recordingEnabled,
            String recordingConsentNotice,
            long recordingStorageQuotaBytes,
            int recordingRetentionDays,
            String status,
            Instant createdAt,
            Instant updatedAt) {}
}
