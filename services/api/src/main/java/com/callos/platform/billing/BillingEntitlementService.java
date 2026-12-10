package com.callos.platform.billing;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.config.BillingProperties;
import com.callos.platform.events.EntitlementChecker;
import com.callos.platform.organization.InvitationRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.transcription.TranscriptionJobRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enforces seat, private storage, monthly transcription, and grace-period entitlements directly
 * inside backend domain services (BILL-002, BILL-015, PRD §5.9).
 */
@Service
public class BillingEntitlementService implements EntitlementChecker {

    private final OrganizationSubscriptionRepository subscriptionRepository;
    private final BillingPlanRepository planRepository;
    private final OrganizationRepository organizationRepository;
    private final MembershipRepository membershipRepository;
    private final InvitationRepository invitationRepository;
    private final RecordingRepository recordingRepository;
    private final TranscriptionJobRepository transcriptionJobRepository;
    private final BillingProperties billingProperties;

    public BillingEntitlementService(
            OrganizationSubscriptionRepository subscriptionRepository,
            BillingPlanRepository planRepository,
            OrganizationRepository organizationRepository,
            MembershipRepository membershipRepository,
            InvitationRepository invitationRepository,
            RecordingRepository recordingRepository,
            TranscriptionJobRepository transcriptionJobRepository,
            BillingProperties billingProperties) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
        this.invitationRepository = invitationRepository;
        this.recordingRepository = recordingRepository;
        this.transcriptionJobRepository = transcriptionJobRepository;
        this.billingProperties = billingProperties;
    }

    @Transactional
    public OrganizationSubscriptionEntity getOrProvisionSubscription(UUID organizationId) {
        return subscriptionRepository.findByOrganizationId(organizationId).orElseGet(() -> {
            BillingPlanEntity trialPlan = planRepository
                    .findById("TRIAL")
                    .orElseThrow(() -> new IllegalStateException("Missing seeded TRIAL billing plan"));
            OrganizationEntity org = organizationRepository.findById(organizationId).orElse(null);
            long initialStorageBytes = org != null && org.getRecordingStorageQuotaBytes() > 0
                    ? Math.max(org.getRecordingStorageQuotaBytes(), trialPlan.getIncludedStorageBytes())
                    : trialPlan.getIncludedStorageBytes();
            Instant now = Instant.now();
            return subscriptionRepository.save(new OrganizationSubscriptionEntity(
                    UUID.randomUUID(),
                    organizationId,
                    trialPlan.getCode(),
                    BillingCycle.MONTHLY,
                    SubscriptionStatus.TRIALING,
                    trialPlan.getIncludedSeats(),
                    initialStorageBytes,
                    0L,
                    trialPlan.getIncludedTranscriptionMinutes(),
                    0,
                    now,
                    now.plus(billingProperties.trialDays(), ChronoUnit.DAYS),
                    now,
                    now));
        });
    }

    @Override
    @Transactional
    public void assertSeatAvailable(UUID organizationId) {
        OrganizationSubscriptionEntity sub = getOrProvisionSubscription(organizationId);
        assertSubscriptionPermitsCapacity(sub);
        long usedSeats = countUsedSeats(organizationId);
        if (usedSeats >= sub.getSeatLimit()) {
            throw new ApiException(
                    HttpStatus.PAYMENT_REQUIRED,
                    "SEAT_LIMIT_EXCEEDED",
                    "Active seat quota reached (" + usedSeats + "/" + sub.getSeatLimit()
                            + "). Upgrade plan or add seats in Billing before inviting more members.");
        }
    }

    @Override
    @Transactional
    public void assertStorageAvailable(UUID organizationId, long incomingBytes) {
        OrganizationSubscriptionEntity sub = getOrProvisionSubscription(organizationId);
        assertSubscriptionPermitsCapacity(sub);
        long usedBytes = recordingRepository.sumAllocatedBytesByOrganization(organizationId);
        long limitBytes = sub.totalStorageBytes();
        if (usedBytes + incomingBytes > limitBytes) {
            throw new ApiException(
                    HttpStatus.PAYMENT_REQUIRED,
                    "STORAGE_ENTITLEMENT_EXCEEDED",
                    "Subscription storage capacity exceeded (" + usedBytes + "/" + limitBytes
                            + " bytes). Upgrade plan or purchase Storage Pack add-on.");
        }
    }

    @Override
    @Transactional
    public void assertTranscriptionMinutesAvailable(UUID organizationId, Integer durationSeconds) {
        OrganizationSubscriptionEntity sub = getOrProvisionSubscription(organizationId);
        assertSubscriptionPermitsCapacity(sub);
        long incomingSec = durationSeconds != null && durationSeconds > 0 ? durationSeconds : 60L;
        long usedSec = transcriptionJobRepository.sumConsumedSecondsSince(
                organizationId, sub.getCurrentPeriodStart());
        long allowedSec = sub.totalTranscriptionMinutes() * 60L;
        if (usedSec + incomingSec > allowedSec) {
            throw new ApiException(
                    HttpStatus.PAYMENT_REQUIRED,
                    "TRANSCRIPTION_QUOTA_EXCEEDED",
                    "Monthly transcription allowance exceeded (" + (usedSec / 60) + "/"
                            + sub.totalTranscriptionMinutes()
                            + " mins). Upgrade plan or add a Transcription Pack.");
        }
    }

    public long countUsedSeats(UUID organizationId) {
        long activeMembers = membershipRepository.countByOrganizationIdAndStatus(organizationId, "ACTIVE");
        long pendingInvites = invitationRepository.countByOrganizationIdAndStatus(organizationId, "PENDING");
        return activeMembers + pendingInvites;
    }

    public long countUsedTranscriptionMinutes(OrganizationSubscriptionEntity sub) {
        long usedSec = transcriptionJobRepository.sumConsumedSecondsSince(
                sub.getOrganizationId(), sub.getCurrentPeriodStart());
        return (usedSec + 59L) / 60L;
    }

    public static void assertSubscriptionPermitsCapacity(OrganizationSubscriptionEntity sub) {
        Instant now = Instant.now();
        if (sub.getStatus() == SubscriptionStatus.TRIALING
                || sub.getStatus() == SubscriptionStatus.ACTIVE) {
            return;
        }
        if (sub.getStatus() == SubscriptionStatus.PAST_DUE) {
            if (sub.getGraceUntil() != null && now.isBefore(sub.getGraceUntil())) {
                return;
            }
            throw new ApiException(
                    HttpStatus.PAYMENT_REQUIRED,
                    "GRACE_PERIOD_EXPIRED",
                    "Subscription payment is past due beyond the 7-day grace window. Complete payment in Billing.");
        }
        if (sub.getStatus() == SubscriptionStatus.CANCELLED
                && now.isBefore(sub.getCurrentPeriodEnd())) {
            return;
        }
        throw new ApiException(
                HttpStatus.PAYMENT_REQUIRED,
                "SUBSCRIPTION_INACTIVE",
                "Subscription is " + sub.getStatus().name() + ". Renew plan in Billing to restore capacity.");
    }
}
