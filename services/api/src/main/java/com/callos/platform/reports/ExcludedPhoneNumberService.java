package com.callos.platform.reports;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.PhoneNumberUtils;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages organization-level excluded phone numbers restricted to Owner/Admin for mutations
 * and applied retroactively to Reports and report exports only (EXC-001..005, TBD-008, TBD-021).
 */
@Service
public class ExcludedPhoneNumberService {

    private final ExcludedPhoneNumberRepository repository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public ExcludedPhoneNumberService(
            ExcludedPhoneNumberRepository repository,
            UserRepository userRepository,
            AuditService auditService) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<ExcludedNumberView> listExcludedNumbers(AuthenticatedPrincipal principal) {
        if (!principal.hasCapability(Capability.REPORTS_READ)
                && !principal.hasCapability(Capability.SETTINGS_MANAGE)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Missing permission to view excluded phone numbers");
        }
        List<ExcludedPhoneNumberEntity> entities =
                repository.findByOrganizationIdOrderByCreatedAtDesc(principal.activeOrganizationId());
        Map<UUID, UserEntity> creators = entities.isEmpty()
                ? Map.of()
                : userRepository
                        .findAllById(entities.stream()
                                .map(ExcludedPhoneNumberEntity::getCreatedByUserId)
                                .collect(Collectors.toSet()))
                        .stream()
                        .collect(Collectors.toMap(UserEntity::getId, u -> u));

        return entities.stream()
                .map(e -> {
                    UserEntity actor = creators.get(e.getCreatedByUserId());
                    return new ExcludedNumberView(
                            e.getId(),
                            e.getPhoneOriginal(),
                            e.getPhoneNormalized(),
                            e.getReason(),
                            e.getCreatedByUserId(),
                            actor != null ? actor.getFullName() : "",
                            e.getCreatedAt());
                })
                .toList();
    }

    @Transactional
    public ExcludedNumberView addExcludedNumber(
            AuthenticatedPrincipal principal, String rawPhone, String reason, String ipAddress) {
        if (!principal.hasCapability(Capability.SETTINGS_MANAGE)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Only Owner or Admin may add excluded phone numbers");
        }
        if (rawPhone == null || rawPhone.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_PHONE", "Phone number is required");
        }

        UUID orgId = principal.activeOrganizationId();
        String original = rawPhone.trim();
        if (original.length() > 64) {
            original = original.substring(0, 64);
        }
        String normalized = PhoneNumberUtils.normalizeToE164(original);

        boolean duplicate = normalized != null
                ? repository.existsByOrganizationIdAndPhoneNormalized(orgId, normalized)
                : repository.existsByOrganizationIdAndPhoneOriginal(orgId, original);
        if (duplicate) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DUPLICATE_EXCLUDED_NUMBER",
                    "This phone number is already excluded from reports");
        }

        Instant now = Instant.now();
        String cleanReason = reason != null && !reason.isBlank()
                ? (reason.trim().length() <= 255 ? reason.trim() : reason.trim().substring(0, 255))
                : null;

        ExcludedPhoneNumberEntity entity = new ExcludedPhoneNumberEntity(
                UUID.randomUUID(),
                orgId,
                original,
                normalized,
                cleanReason,
                principal.userId(),
                now);
        repository.save(entity);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "EXCLUDED_NUMBER_ADDED",
                "ExcludedPhoneNumber",
                entity.getId().toString(),
                Map.of(
                        "phoneOriginal", original,
                        "phoneNormalized", normalized != null ? normalized : ""),
                ipAddress);

        return new ExcludedNumberView(
                entity.getId(),
                entity.getPhoneOriginal(),
                entity.getPhoneNormalized(),
                entity.getReason(),
                principal.userId(),
                principal.fullName(),
                entity.getCreatedAt());
    }

    @Transactional
    public void removeExcludedNumber(
            AuthenticatedPrincipal principal, UUID exclusionId, String ipAddress) {
        if (!principal.hasCapability(Capability.SETTINGS_MANAGE)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Only Owner or Admin may remove excluded phone numbers");
        }
        UUID orgId = principal.activeOrganizationId();
        ExcludedPhoneNumberEntity entity = repository
                .findByIdAndOrganizationId(exclusionId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "EXCLUDED_NUMBER_NOT_FOUND",
                        "Excluded phone number entry not found"));
        repository.delete(entity);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "EXCLUDED_NUMBER_REMOVED",
                "ExcludedPhoneNumber",
                exclusionId.toString(),
                Map.of("phoneOriginal", entity.getPhoneOriginal()),
                ipAddress);
    }

    @Transactional(readOnly = true)
    public ExcludedMatcher resolveMatcher(UUID organizationId) {
        List<ExcludedPhoneNumberEntity> list =
                repository.findByOrganizationIdOrderByCreatedAtDesc(organizationId);
        if (list.isEmpty()) {
            return ExcludedMatcher.EMPTY;
        }
        Set<String> normalizedSet = new HashSet<>();
        Set<String> originalSet = new HashSet<>();
        for (ExcludedPhoneNumberEntity entry : list) {
            if (entry.getPhoneNormalized() != null) {
                normalizedSet.add(entry.getPhoneNormalized());
            }
            originalSet.add(entry.getPhoneOriginal());
        }
        return new ExcludedMatcher(Set.copyOf(normalizedSet), Set.copyOf(originalSet));
    }

    public record ExcludedMatcher(Set<String> normalizedNumbers, Set<String> originalNumbers) {
        public static final ExcludedMatcher EMPTY = new ExcludedMatcher(Set.of(), Set.of());

        public boolean matches(CallEventEntity call) {
            if (normalizedNumbers.isEmpty() && originalNumbers.isEmpty()) {
                return false;
            }
            if (call.getPhoneNormalized() != null && normalizedNumbers.contains(call.getPhoneNormalized())) {
                return true;
            }
            return originalNumbers.contains(call.getPhoneOriginal());
        }
    }

    public record ExcludedNumberView(
            UUID id,
            String phoneOriginal,
            String phoneNormalized,
            String reason,
            UUID createdByUserId,
            String createdByName,
            Instant createdAt) {}
}
