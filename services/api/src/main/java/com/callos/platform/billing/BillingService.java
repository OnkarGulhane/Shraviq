package com.callos.platform.billing;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.billing.GstTaxCalculator.TaxBreakdown;
import com.callos.platform.billing.PaymentProviderPort.CreateOrderRequest;
import com.callos.platform.billing.PaymentProviderPort.CreateOrderResult;
import com.callos.platform.config.BillingProperties;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.recordings.AudioValidationService;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TokenCryptoService;
import com.callos.platform.storage.StoragePort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates subscription plans, capacity add-ons, Razorpay/mock checkout creation,
 * server-verified idempotent webhook activation, grace-period downgrades, GST invoices,
 * and authenticated invoice PDF downloads (BILL-001..015, UC-09, DATA-008).
 */
@Service
public class BillingService {

    private static final DateTimeFormatter MONTH_KEY_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMM").withZone(ZoneOffset.UTC);

    private final BillingPlanRepository planRepository;
    private final BillingAddonRepository addonRepository;
    private final OrganizationSubscriptionRepository subscriptionRepository;
    private final PaymentCheckoutSessionRepository checkoutRepository;
    private final PaymentTransactionRepository paymentRepository;
    private final BillingInvoiceRepository invoiceRepository;
    private final BillingWebhookEventRepository webhookEventRepository;
    private final OrganizationRepository organizationRepository;
    private final RecordingRepository recordingRepository;
    private final BillingEntitlementService entitlementService;
    private final PaymentProviderPort paymentProviderPort;
    private final GstTaxCalculator taxCalculator;
    private final InvoicePdfGenerator pdfGenerator;
    private final StoragePort storagePort;
    private final TokenCryptoService tokenCryptoService;
    private final TenantAccessService tenantAccessService;
    private final AuditService auditService;
    private final BillingProperties billingProperties;
    private final ObjectMapper objectMapper;

    public BillingService(
            BillingPlanRepository planRepository,
            BillingAddonRepository addonRepository,
            OrganizationSubscriptionRepository subscriptionRepository,
            PaymentCheckoutSessionRepository checkoutRepository,
            PaymentTransactionRepository paymentRepository,
            BillingInvoiceRepository invoiceRepository,
            BillingWebhookEventRepository webhookEventRepository,
            OrganizationRepository organizationRepository,
            RecordingRepository recordingRepository,
            BillingEntitlementService entitlementService,
            PaymentProviderPort paymentProviderPort,
            GstTaxCalculator taxCalculator,
            InvoicePdfGenerator pdfGenerator,
            StoragePort storagePort,
            TokenCryptoService tokenCryptoService,
            TenantAccessService tenantAccessService,
            AuditService auditService,
            BillingProperties billingProperties,
            ObjectMapper objectMapper) {
        this.planRepository = planRepository;
        this.addonRepository = addonRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.checkoutRepository = checkoutRepository;
        this.paymentRepository = paymentRepository;
        this.invoiceRepository = invoiceRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.organizationRepository = organizationRepository;
        this.recordingRepository = recordingRepository;
        this.entitlementService = entitlementService;
        this.paymentProviderPort = paymentProviderPort;
        this.taxCalculator = taxCalculator;
        this.pdfGenerator = pdfGenerator;
        this.storagePort = storagePort;
        this.tokenCryptoService = tokenCryptoService;
        this.tenantAccessService = tenantAccessService;
        this.auditService = auditService;
        this.billingProperties = billingProperties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public BillingOverviewResponse getOverview(AuthenticatedPrincipal principal) {
        tenantAccessService.resolveCrmScope(principal, Capability.BILLING_MANAGE, null);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        OrganizationSubscriptionEntity sub = entitlementService.getOrProvisionSubscription(org.getId());

        long usedSeats = entitlementService.countUsedSeats(org.getId());
        long usedStorageBytes = recordingRepository.sumAllocatedBytesByOrganization(org.getId());
        long usedTranscriptionMinutes = entitlementService.countUsedTranscriptionMinutes(sub);

        List<PlanView> plans = planRepository.findByActiveTrueOrderBySortOrderAsc().stream()
                .map(p -> new PlanView(
                        p.getCode(),
                        p.getDisplayName(),
                        p.getDescription(),
                        p.getMonthlyPricePerSeatPaise(),
                        p.getAnnualPricePerSeatPaise(),
                        p.getCurrency(),
                        p.getIncludedSeats(),
                        p.getIncludedStorageBytes(),
                        p.getIncludedTranscriptionMinutes(),
                        p.getCode().equals(sub.getPlanCode()),
                        !"TRIAL".equals(p.getCode())))
                .toList();

        List<AddonView> addons = addonRepository.findByActiveTrueOrderByMonthlyPricePaiseAsc().stream()
                .map(a -> new AddonView(
                        a.getCode(),
                        a.getDisplayName(),
                        a.getDescription(),
                        a.getAddonType(),
                        a.getMonthlyPricePaise(),
                        a.getCurrency(),
                        a.getStorageDeltaBytes(),
                        a.getTranscriptionMinutesDelta()))
                .toList();

        return new BillingOverviewResponse(
                toSubscriptionView(sub, usedSeats, usedStorageBytes, usedTranscriptionMinutes),
                plans,
                addons,
                paymentProviderPort.providerName(),
                billingProperties.sellerLegalName(),
                billingProperties.sellerGstin(),
                billingProperties.sellerState());
    }

    /**
     * Initializes a checkout session via the payment provider.
     * Per BILL-014, creating or returning from checkout NEVER activates entitlements directly.
     */
    @Transactional
    public CheckoutSessionView createCheckoutSession(
            AuthenticatedPrincipal principal, CreateCheckoutCommand cmd, String ipAddress) {
        tenantAccessService.resolveCrmScope(principal, Capability.BILLING_MANAGE, null);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        OrganizationSubscriptionEntity sub = entitlementService.getOrProvisionSubscription(org.getId());

        if (cmd.checkoutType() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CHECKOUT", "checkoutType is required");
        }

        long usedSeats = entitlementService.countUsedSeats(org.getId());
        long usedStorage = recordingRepository.sumAllocatedBytesByOrganization(org.getId());

        String targetPlanCode = sub.getPlanCode();
        BillingCycle targetCycle = cmd.billingCycle() != null ? cmd.billingCycle() : sub.getBillingCycle();
        Integer targetSeatCount = null;
        String addonCode = null;
        int addonQuantity = 1;
        long subtotalPaise;
        String receiptPrefix;

        switch (cmd.checkoutType()) {
            case PLAN_CHANGE -> {
                if (cmd.planCode() == null || cmd.planCode().isBlank()) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "PLAN_REQUIRED", "Target planCode is required");
                }
                String normalizedPlan = cmd.planCode().trim().toUpperCase(Locale.ROOT);
                if ("TRIAL".equals(normalizedPlan)) {
                    throw new ApiException(
                            HttpStatus.BAD_REQUEST, "INVALID_PLAN", "Cannot initiate paid checkout for TRIAL plan");
                }
                BillingPlanEntity plan = planRepository
                        .findById(normalizedPlan)
                        .filter(BillingPlanEntity::isActive)
                        .orElseThrow(() -> new ApiException(
                                HttpStatus.NOT_FOUND, "PLAN_NOT_FOUND", "Selected billing plan does not exist"));

                int requestedSeats = cmd.seatCount() != null ? cmd.seatCount() : Math.max(1, (int) usedSeats);
                if (requestedSeats < 1) {
                    throw new ApiException(
                            HttpStatus.BAD_REQUEST, "INVALID_SEAT_COUNT", "At least 1 seat is required");
                }
                if (requestedSeats < usedSeats) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "DOWNGRADE_SEAT_CONFLICT",
                            "Requested seats (" + requestedSeats + ") is below active + pending members ("
                                    + usedSeats + ")");
                }
                long newTotalStorage = plan.getIncludedStorageBytes() + sub.getAddonStorageBytes();
                if (usedStorage > newTotalStorage) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "DOWNGRADE_QUOTA_CONFLICT",
                            "Current storage usage exceeds target plan capacity; delete older recordings before downgrading");
                }

                long perSeat = targetCycle == BillingCycle.ANNUAL
                        ? plan.getAnnualPricePerSeatPaise()
                        : plan.getMonthlyPricePerSeatPaise();
                subtotalPaise = perSeat * requestedSeats;
                targetPlanCode = plan.getCode();
                targetSeatCount = requestedSeats;
                receiptPrefix = "plan_" + plan.getCode().toLowerCase(Locale.ROOT);
            }
            case SEAT_ADDON -> {
                if ("TRIAL".equals(sub.getPlanCode())) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "PAID_PLAN_REQUIRED",
                            "Select STARTER or GROWTH plan before purchasing extra seats");
                }
                BillingPlanEntity currentPlan = planRepository
                        .findById(sub.getPlanCode())
                        .orElseThrow(() -> new IllegalStateException("Active plan not found"));
                int addSeats = cmd.seatCount() != null ? cmd.seatCount() : 1;
                if (addSeats < 1 || addSeats > 500) {
                    throw new ApiException(
                            HttpStatus.BAD_REQUEST, "INVALID_SEAT_COUNT", "Seat quantity must be between 1 and 500");
                }
                long perSeat = sub.getBillingCycle() == BillingCycle.ANNUAL
                        ? currentPlan.getAnnualPricePerSeatPaise()
                        : currentPlan.getMonthlyPricePerSeatPaise();
                subtotalPaise = perSeat * addSeats;
                targetCycle = sub.getBillingCycle();
                targetSeatCount = addSeats;
                receiptPrefix = "seats_" + addSeats;
            }
            case ADDON_PURCHASE -> {
                if ("TRIAL".equals(sub.getPlanCode())) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "PAID_PLAN_REQUIRED",
                            "Upgrade to STARTER or GROWTH plan before adding capacity packs");
                }
                if (cmd.addonCode() == null || cmd.addonCode().isBlank()) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "ADDON_REQUIRED", "addonCode is required");
                }
                String normalizedAddon = cmd.addonCode().trim().toUpperCase(Locale.ROOT);
                BillingAddonEntity addon = addonRepository
                        .findById(normalizedAddon)
                        .filter(BillingAddonEntity::isActive)
                        .orElseThrow(() -> new ApiException(
                                HttpStatus.NOT_FOUND, "ADDON_NOT_FOUND", "Selected billing add-on not found"));
                int qty = cmd.quantity() != null ? cmd.quantity() : 1;
                if (qty < 1 || qty > 50) {
                    throw new ApiException(
                            HttpStatus.BAD_REQUEST, "INVALID_QUANTITY", "Add-on quantity must be between 1 and 50");
                }
                addonCode = addon.getCode();
                addonQuantity = qty;
                subtotalPaise = addon.getMonthlyPricePaise() * qty;
                receiptPrefix = "addon_" + addon.getCode().toLowerCase(Locale.ROOT);
            }
            default -> throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_CHECKOUT", "Unsupported checkoutType");
        }

        TaxBreakdown tax = taxCalculator.calculate(subtotalPaise, org.getState());
        UUID sessionId = UUID.randomUUID();
        String receipt = receiptPrefix + "_" + sessionId.toString().substring(0, 8);
        CreateOrderResult orderResult = paymentProviderPort.createOrder(new CreateOrderRequest(
                org.getId(),
                sessionId,
                tax.totalPaise(),
                org.getCurrency(),
                receipt,
                Map.of(
                        "organizationId", org.getId().toString(),
                        "checkoutSessionId", sessionId.toString(),
                        "checkoutType", cmd.checkoutType().name())));

        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(billingProperties.checkoutTtlSeconds());
        PaymentCheckoutSessionEntity entity = new PaymentCheckoutSessionEntity(
                sessionId,
                org.getId(),
                principal.userId(),
                cmd.checkoutType(),
                targetPlanCode,
                targetCycle,
                targetSeatCount,
                addonCode,
                addonQuantity,
                tax.subtotalPaise(),
                tax.cgstPaise(),
                tax.sgstPaise(),
                tax.igstPaise(),
                tax.taxTotalPaise(),
                tax.totalPaise(),
                org.getCurrency(),
                paymentProviderPort.providerName(),
                orderResult.providerOrderId(),
                CheckoutSessionStatus.CREATED,
                expiresAt,
                now,
                now);
        checkoutRepository.save(entity);

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "BILLING_CHECKOUT_CREATED",
                "PaymentCheckoutSession",
                entity.getId().toString(),
                Map.of(
                        "checkoutType", cmd.checkoutType().name(),
                        "totalPaise", tax.totalPaise(),
                        "provider", entity.getProvider()),
                ipAddress);

        return new CheckoutSessionView(
                entity.getId(),
                entity.getCheckoutType(),
                entity.getTargetPlanCode(),
                entity.getTargetBillingCycle(),
                entity.getTargetSeatCount(),
                entity.getAddonCode(),
                entity.getAddonQuantity(),
                entity.getSubtotalPaise(),
                entity.getCgstPaise(),
                entity.getSgstPaise(),
                entity.getIgstPaise(),
                entity.getTaxTotalPaise(),
                entity.getTotalPaise(),
                entity.getCurrency(),
                entity.getProvider(),
                entity.getProviderOrderId(),
                orderResult.keyId(),
                orderResult.checkoutMode(),
                entity.getStatus(),
                entity.getExpiresAt());
    }

    /**
     * Server-side verified & idempotent payment webhook handler (BILL-007, BILL-008, BILL-014, DATA-008).
     */
    @Transactional
    public WebhookProcessResult processWebhook(
            String signatureHeader, String rawPayload, String ipAddress) {
        if (!paymentProviderPort.verifyWebhookSignature(rawPayload, signatureHeader)) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_PAYMENT_SIGNATURE",
                    "Payment provider webhook signature verification failed");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawPayload);
        } catch (Exception ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_PAYLOAD", "Malformed JSON webhook body");
        }

        String provider = paymentProviderPort.providerName();
        String eventId = firstNonBlank(root.path("eventId").asText(""), root.path("id").asText(""));
        String eventType = firstNonBlank(
                root.path("eventType").asText(""), root.path("event").asText(""));
        if (eventId.isBlank() || eventType.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_WEBHOOK_PAYLOAD",
                    "Webhook eventId and eventType are required");
        }

        if (webhookEventRepository.findByProviderAndProviderEventId(provider, eventId).isPresent()) {
            return new WebhookProcessResult(true, true, "DUPLICATE_IGNORED", eventId, null);
        }

        JsonNode entityNode = root.path("payload").path("payment").path("entity");
        String providerOrderId = firstNonBlank(
                root.path("providerOrderId").asText(""), entityNode.path("order_id").asText(""));
        String providerPaymentId = firstNonBlank(
                root.path("providerPaymentId").asText(""),
                entityNode.path("id").asText(""),
                "pay_" + eventId);
        String paymentMethod = firstNonBlank(
                root.path("paymentMethod").asText(""),
                entityNode.path("method").asText("ONLINE")).toUpperCase(Locale.ROOT);

        Instant now = Instant.now();
        UUID orgId = null;
        UUID createdInvoiceId = null;

        if ("payment.captured".equalsIgnoreCase(eventType)) {
            PaymentCheckoutSessionEntity session = checkoutRepository
                    .findByProviderOrderId(providerOrderId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND, "CHECKOUT_SESSION_NOT_FOUND", "Unknown checkout order"));
            orgId = session.getOrganizationId();

            long paidPaise = root.has("amountPaise")
                    ? root.path("amountPaise").asLong(session.getTotalPaise())
                    : entityNode.path("amount").asLong(session.getTotalPaise());
            if (paidPaise != session.getTotalPaise()) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "PAYMENT_AMOUNT_MISMATCH",
                        "Captured payment amount does not match checkout total");
            }

            if (session.getStatus() != CheckoutSessionStatus.PAID) {
                session.setStatus(CheckoutSessionStatus.PAID);
                session.setUpdatedAt(now);
                checkoutRepository.save(session);

                PaymentTransactionEntity tx = paymentRepository.save(new PaymentTransactionEntity(
                        UUID.randomUUID(),
                        orgId,
                        session.getId(),
                        provider,
                        providerPaymentId,
                        providerOrderId,
                        paidPaise,
                        session.getCurrency(),
                        paymentMethod,
                        PaymentStatus.PAID,
                        now,
                        now,
                        now));

                applySessionEntitlements(session, now);
                BillingInvoiceEntity invoice = createAndStoreInvoice(session, tx, now);
                createdInvoiceId = invoice.getId();

                auditService.record(
                        orgId,
                        session.getInitiatedByUserId(),
                        null,
                        "PAYMENT_CAPTURED_AND_INVOICED",
                        "BillingInvoice",
                        invoice.getId().toString(),
                        Map.of(
                                "invoiceNumber", invoice.getInvoiceNumber(),
                                "totalPaise", invoice.getTotalPaise(),
                                "providerPaymentId", providerPaymentId),
                        ipAddress);
            }
        } else if ("payment.failed".equalsIgnoreCase(eventType)) {
            PaymentCheckoutSessionEntity session = checkoutRepository
                    .findByProviderOrderId(providerOrderId)
                    .orElse(null);
            if (session != null) {
                orgId = session.getOrganizationId();
                session.setStatus(CheckoutSessionStatus.FAILED);
                session.setUpdatedAt(now);
                checkoutRepository.save(session);

                PaymentTransactionEntity failedTx = new PaymentTransactionEntity(
                        UUID.randomUUID(),
                        orgId,
                        session.getId(),
                        provider,
                        providerPaymentId,
                        providerOrderId,
                        session.getTotalPaise(),
                        session.getCurrency(),
                        paymentMethod,
                        PaymentStatus.FAILED,
                        null,
                        now,
                        now);
                failedTx.setFailureCode(firstNonBlank(root.path("failureCode").asText(""), "GATEWAY_DECLINED"));
                failedTx.setFailureReason(
                        firstNonBlank(root.path("failureReason").asText(""), "Payment authorization failed"));
                paymentRepository.save(failedTx);

                OrganizationSubscriptionEntity sub = entitlementService.getOrProvisionSubscription(orgId);
                if (!"TRIAL".equals(sub.getPlanCode())) {
                    sub.setStatus(SubscriptionStatus.PAST_DUE);
                    sub.setGraceUntil(now.plus(billingProperties.gracePeriodDays(), ChronoUnit.DAYS));
                    sub.setUpdatedAt(now);
                    subscriptionRepository.save(sub);
                }

                auditService.record(
                        orgId,
                        session.getInitiatedByUserId(),
                        null,
                        "PAYMENT_FAILED_GRACE_STARTED",
                        "PaymentTransaction",
                        failedTx.getId().toString(),
                        Map.of("failureCode", failedTx.getFailureCode()),
                        ipAddress);
            }
        } else if ("refund.processed".equalsIgnoreCase(eventType)) {
            PaymentTransactionEntity tx = paymentRepository
                    .findByProviderPaymentId(providerPaymentId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment transaction not found"));
            orgId = tx.getOrganizationId();
            long refundDelta = root.has("refundAmountPaise")
                    ? root.path("refundAmountPaise").asLong(tx.getAmountPaise())
                    : tx.getAmountPaise();
            long updatedRefunded = Math.min(tx.getAmountPaise(), tx.getRefundedPaise() + Math.max(0, refundDelta));
            tx.setRefundedPaise(updatedRefunded);
            tx.setStatus(
                    updatedRefunded >= tx.getAmountPaise()
                            ? PaymentStatus.REFUNDED
                            : PaymentStatus.PARTIALLY_REFUNDED);
            tx.setUpdatedAt(now);
            paymentRepository.save(tx);

            if (tx.getStatus() == PaymentStatus.REFUNDED) {
                invoiceRepository.findByPaymentTransactionId(tx.getId()).ifPresent(inv -> {
                    inv.setStatus(InvoiceStatus.REFUNDED);
                    invoiceRepository.save(inv);
                });
            }

            auditService.record(
                    orgId,
                    null,
                    null,
                    "PAYMENT_REFUND_RECORDED",
                    "PaymentTransaction",
                    tx.getId().toString(),
                    Map.of("refundedPaise", updatedRefunded, "status", tx.getStatus().name()),
                    ipAddress);
        } else {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "UNSUPPORTED_WEBHOOK_EVENT", "Unsupported billing webhook event type");
        }

        String payloadHash = AudioValidationService.computeSha256Hex(rawPayload.getBytes(StandardCharsets.UTF_8));
        try {
            webhookEventRepository.saveAndFlush(new BillingWebhookEventEntity(
                    UUID.randomUUID(),
                    provider,
                    eventId,
                    eventType,
                    orgId,
                    true,
                    "PROCESSED",
                    payloadHash,
                    now));
        } catch (DataIntegrityViolationException duplicate) {
            return new WebhookProcessResult(true, true, "DUPLICATE_IGNORED", eventId, createdInvoiceId);
        }

        return new WebhookProcessResult(true, false, "PROCESSED", eventId, createdInvoiceId);
    }

    @Transactional
    public SubscriptionView cancelSubscription(
            AuthenticatedPrincipal principal, String reason, String ipAddress) {
        tenantAccessService.resolveCrmScope(principal, Capability.BILLING_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        OrganizationSubscriptionEntity sub = entitlementService.getOrProvisionSubscription(orgId);
        Instant now = Instant.now();

        if (sub.getStatus() == SubscriptionStatus.TRIALING) {
            sub.setStatus(SubscriptionStatus.CANCELLED);
        }
        sub.setCancelAtPeriodEnd(true);
        sub.setCancelledAt(now);
        sub.setUpdatedAt(now);
        subscriptionRepository.save(sub);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "BILLING_SUBSCRIPTION_CANCELLED",
                "OrganizationSubscription",
                sub.getId().toString(),
                Map.of(
                        "planCode", sub.getPlanCode(),
                        "reason", reason != null ? reason.trim() : "Cancelled by owner"),
                ipAddress);

        return toSubscriptionView(
                sub,
                entitlementService.countUsedSeats(orgId),
                recordingRepository.sumAllocatedBytesByOrganization(orgId),
                entitlementService.countUsedTranscriptionMinutes(sub));
    }

    @Transactional(readOnly = true)
    public List<PaymentTransactionView> listPayments(AuthenticatedPrincipal principal) {
        tenantAccessService.resolveCrmScope(principal, Capability.BILLING_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        return paymentRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId).stream()
                .map(p -> new PaymentTransactionView(
                        p.getId(),
                        p.getCheckoutSessionId(),
                        p.getProvider(),
                        p.getProviderPaymentId(),
                        p.getProviderOrderId(),
                        p.getAmountPaise(),
                        p.getRefundedPaise(),
                        p.getCurrency(),
                        p.getPaymentMethod(),
                        p.getStatus(),
                        p.getFailureCode(),
                        p.getFailureReason(),
                        p.getPaidAt(),
                        p.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InvoiceView> listInvoices(AuthenticatedPrincipal principal) {
        tenantAccessService.resolveCrmScope(principal, Capability.BILLING_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        return invoiceRepository.findByOrganizationIdOrderByIssuedAtDesc(orgId).stream()
                .map(BillingService::toInvoiceView)
                .toList();
    }

    @Transactional
    public InvoiceDownloadUrlView createInvoiceDownloadUrl(
            AuthenticatedPrincipal principal, UUID invoiceId, String ipAddress) {
        tenantAccessService.resolveCrmScope(principal, Capability.BILLING_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        BillingInvoiceEntity invoice = invoiceRepository
                .findByIdAndOrganizationId(invoiceId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Invoice not found"));

        String rawToken = tokenCryptoService.generateOpaqueToken();
        String hash = tokenCryptoService.sha256Hex(rawToken);
        Instant expiresAt = Instant.now().plusSeconds(billingProperties.invoiceUrlTtlSeconds());
        invoice.setDownloadTokenHash(hash);
        invoice.setDownloadTokenExpiresAt(expiresAt);
        invoiceRepository.save(invoice);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "INVOICE_DOWNLOAD_URL_ISSUED",
                "BillingInvoice",
                invoiceId.toString(),
                Map.of("invoiceNumber", invoice.getInvoiceNumber()),
                ipAddress);

        return new InvoiceDownloadUrlView(
                "/api/v1/billing/invoices/" + invoiceId + "/download?token=" + rawToken,
                invoice.getInvoiceNumber() + ".pdf",
                expiresAt);
    }

    @Transactional(readOnly = true)
    public InvoicePdfPayload downloadInvoicePdf(
            AuthenticatedPrincipal principal, UUID invoiceId, String token, String ipAddress) {
        tenantAccessService.resolveCrmScope(principal, Capability.BILLING_MANAGE, null);
        UUID orgId = principal.activeOrganizationId();
        BillingInvoiceEntity invoice = invoiceRepository
                .findByIdAndOrganizationId(invoiceId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Invoice not found"));

        if (token == null
                || token.isBlank()
                || invoice.getDownloadTokenHash() == null
                || invoice.getDownloadTokenExpiresAt() == null
                || invoice.getDownloadTokenExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "INVALID_INVOICE_TOKEN", "Invoice download token is invalid or expired");
        }
        String candidateHash = tokenCryptoService.sha256Hex(token.trim());
        boolean matches = MessageDigest.isEqual(
                candidateHash.getBytes(StandardCharsets.UTF_8),
                invoice.getDownloadTokenHash().getBytes(StandardCharsets.UTF_8));
        if (!matches) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "INVALID_INVOICE_TOKEN", "Invoice download token is invalid or expired");
        }

        byte[] pdfBytes = storagePort.getObject(invoice.getPdfStorageKey());
        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "INVOICE_PDF_DOWNLOADED",
                "BillingInvoice",
                invoiceId.toString(),
                Map.of("invoiceNumber", invoice.getInvoiceNumber()),
                ipAddress);

        return new InvoicePdfPayload(invoice.getInvoiceNumber() + ".pdf", pdfBytes);
    }

    private void applySessionEntitlements(PaymentCheckoutSessionEntity session, Instant now) {
        OrganizationSubscriptionEntity sub =
                entitlementService.getOrProvisionSubscription(session.getOrganizationId());
        OrganizationEntity org = organizationRepository
                .findById(session.getOrganizationId())
                .orElseThrow(() -> new IllegalStateException("Organization missing"));

        switch (session.getCheckoutType()) {
            case PLAN_CHANGE -> {
                BillingPlanEntity targetPlan = planRepository
                        .findById(session.getTargetPlanCode())
                        .orElseThrow(() -> new IllegalStateException("Target plan missing"));
                sub.setPlanCode(targetPlan.getCode());
                sub.setBillingCycle(session.getTargetBillingCycle());
                sub.setSeatLimit(session.getTargetSeatCount() != null
                        ? session.getTargetSeatCount()
                        : targetPlan.getIncludedSeats());
                sub.setBaseStorageBytes(targetPlan.getIncludedStorageBytes());
                sub.setBaseTranscriptionMinutes(targetPlan.getIncludedTranscriptionMinutes());
                sub.setStatus(SubscriptionStatus.ACTIVE);
                sub.setGraceUntil(null);
                sub.setCancelAtPeriodEnd(false);
                sub.setCancelledAt(null);
                sub.setCurrentPeriodStart(now);
                sub.setCurrentPeriodEnd(
                        session.getTargetBillingCycle() == BillingCycle.ANNUAL
                                ? now.plus(365, ChronoUnit.DAYS)
                                : now.plus(30, ChronoUnit.DAYS));
            }
            case SEAT_ADDON -> {
                int added = session.getTargetSeatCount() != null ? session.getTargetSeatCount() : 1;
                sub.setSeatLimit(sub.getSeatLimit() + added);
                sub.setStatus(SubscriptionStatus.ACTIVE);
                sub.setGraceUntil(null);
            }
            case ADDON_PURCHASE -> {
                BillingAddonEntity addon = addonRepository
                        .findById(session.getAddonCode())
                        .orElseThrow(() -> new IllegalStateException("Addon missing"));
                int qty = Math.max(1, session.getAddonQuantity());
                sub.setAddonStorageBytes(sub.getAddonStorageBytes() + addon.getStorageDeltaBytes() * qty);
                sub.setAddonTranscriptionMinutes(
                        sub.getAddonTranscriptionMinutes() + addon.getTranscriptionMinutesDelta() * qty);
                sub.setStatus(SubscriptionStatus.ACTIVE);
                sub.setGraceUntil(null);
            }
        }
        sub.setUpdatedAt(now);
        subscriptionRepository.save(sub);

        org.setRecordingStorageQuotaBytes(sub.totalStorageBytes());
        org.setUpdatedAt(now);
        organizationRepository.save(org);
    }

    private BillingInvoiceEntity createAndStoreInvoice(
            PaymentCheckoutSessionEntity session, PaymentTransactionEntity tx, Instant issuedAt) {
        OrganizationEntity org = organizationRepository
                .findById(session.getOrganizationId())
                .orElseThrow(() -> new IllegalStateException("Organization missing"));

        String monthKey = MONTH_KEY_FORMAT.format(issuedAt);
        int nextSeq = invoiceRepository.findMaxSequenceForMonth(monthKey) + 1;
        String invoiceNumber = String.format("INV-%s-%06d", monthKey, nextSeq);
        UUID invoiceId = UUID.randomUUID();
        String storageKey = "invoices/" + org.getId() + "/" + invoiceId + ".pdf";

        TaxBreakdown tax = taxCalculator.calculate(session.getSubtotalPaise(), org.getState());
        String description = buildLineDescription(session);
        String buyerAddress = joinNonBlank(org.getAddressLine(), org.getCity(), org.getPostalCode(), org.getCountry());

        BillingInvoiceEntity invoice = new BillingInvoiceEntity(
                invoiceId,
                org.getId(),
                tx.getId(),
                invoiceNumber,
                monthKey,
                nextSeq,
                InvoiceStatus.PAID,
                billingProperties.sellerLegalName(),
                billingProperties.sellerGstin(),
                billingProperties.sellerState(),
                org.getName(),
                org.getTaxId(),
                org.getState(),
                buyerAddress,
                description,
                "998314",
                session.getCurrency(),
                session.getSubtotalPaise(),
                tax.cgstRateBps(),
                session.getCgstPaise(),
                tax.sgstRateBps(),
                session.getSgstPaise(),
                tax.igstRateBps(),
                session.getIgstPaise(),
                session.getTaxTotalPaise(),
                session.getTotalPaise(),
                tx.getPaymentMethod(),
                storageKey,
                issuedAt,
                issuedAt);

        byte[] pdfBytes = pdfGenerator.renderInvoicePdf(invoice, tx.getProviderPaymentId());
        storagePort.putObject(storageKey, pdfBytes, "application/pdf");
        return invoiceRepository.save(invoice);
    }

    private static String buildLineDescription(PaymentCheckoutSessionEntity session) {
        return switch (session.getCheckoutType()) {
            case PLAN_CHANGE -> "CallOS "
                    + session.getTargetPlanCode()
                    + " Plan ("
                    + session.getTargetBillingCycle()
                    + ") x "
                    + session.getTargetSeatCount()
                    + " seats";
            case SEAT_ADDON -> "CallOS Additional Seats x " + session.getTargetSeatCount();
            case ADDON_PURCHASE -> "CallOS Capacity Add-on ("
                    + session.getAddonCode()
                    + ") x "
                    + session.getAddonQuantity();
        };
    }

    private static String joinNonBlank(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private static SubscriptionView toSubscriptionView(
            OrganizationSubscriptionEntity sub,
            long usedSeats,
            long usedStorageBytes,
            long usedTranscriptionMinutes) {
        return new SubscriptionView(
                sub.getId(),
                sub.getPlanCode(),
                sub.getBillingCycle(),
                sub.getStatus(),
                sub.getSeatLimit(),
                usedSeats,
                sub.getBaseStorageBytes(),
                sub.getAddonStorageBytes(),
                sub.totalStorageBytes(),
                usedStorageBytes,
                sub.getBaseTranscriptionMinutes(),
                sub.getAddonTranscriptionMinutes(),
                sub.totalTranscriptionMinutes(),
                usedTranscriptionMinutes,
                sub.getCurrentPeriodStart(),
                sub.getCurrentPeriodEnd(),
                sub.getGraceUntil(),
                sub.isCancelAtPeriodEnd(),
                sub.getCancelledAt());
    }

    private static InvoiceView toInvoiceView(BillingInvoiceEntity inv) {
        return new InvoiceView(
                inv.getId(),
                inv.getPaymentTransactionId(),
                inv.getInvoiceNumber(),
                inv.getStatus(),
                inv.getSellerLegalName(),
                inv.getSellerGstin(),
                inv.getSellerState(),
                inv.getBuyerName(),
                inv.getBuyerGstin(),
                inv.getBuyerState(),
                inv.getLineDescription(),
                inv.getSacCode(),
                inv.getCurrency(),
                inv.getSubtotalPaise(),
                inv.getCgstRateBps(),
                inv.getCgstPaise(),
                inv.getSgstRateBps(),
                inv.getSgstPaise(),
                inv.getIgstRateBps(),
                inv.getIgstPaise(),
                inv.getTaxTotalPaise(),
                inv.getTotalPaise(),
                inv.getPaymentMethod(),
                inv.getIssuedAt());
    }

    public record CreateCheckoutCommand(
            CheckoutType checkoutType,
            String planCode,
            BillingCycle billingCycle,
            Integer seatCount,
            String addonCode,
            Integer quantity) {}

    public record SubscriptionView(
            UUID id,
            String planCode,
            BillingCycle billingCycle,
            SubscriptionStatus status,
            int seatLimit,
            long usedSeats,
            long baseStorageBytes,
            long addonStorageBytes,
            long totalStorageBytes,
            long usedStorageBytes,
            int baseTranscriptionMinutes,
            int addonTranscriptionMinutes,
            int totalTranscriptionMinutes,
            long usedTranscriptionMinutes,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            Instant graceUntil,
            boolean cancelAtPeriodEnd,
            Instant cancelledAt) {}

    public record PlanView(
            String code,
            String displayName,
            String description,
            long monthlyPricePerSeatPaise,
            long annualPricePerSeatPaise,
            String currency,
            int includedSeats,
            long includedStorageBytes,
            int includedTranscriptionMinutes,
            boolean currentPlan,
            boolean selectable) {}

    public record AddonView(
            String code,
            String displayName,
            String description,
            String addonType,
            long monthlyPricePaise,
            String currency,
            long storageDeltaBytes,
            int transcriptionMinutesDelta) {}

    public record BillingOverviewResponse(
            SubscriptionView subscription,
            List<PlanView> availablePlans,
            List<AddonView> availableAddons,
            String activeProvider,
            String sellerLegalName,
            String sellerGstin,
            String sellerState) {}

    public record CheckoutSessionView(
            UUID id,
            CheckoutType checkoutType,
            String targetPlanCode,
            BillingCycle targetBillingCycle,
            Integer targetSeatCount,
            String addonCode,
            int addonQuantity,
            long subtotalPaise,
            long cgstPaise,
            long sgstPaise,
            long igstPaise,
            long taxTotalPaise,
            long totalPaise,
            String currency,
            String provider,
            String providerOrderId,
            String providerKeyId,
            String checkoutMode,
            CheckoutSessionStatus status,
            Instant expiresAt) {}

    public record WebhookProcessResult(
            boolean accepted,
            boolean duplicateIgnored,
            String processingStatus,
            String eventId,
            UUID invoiceId) {}

    public record PaymentTransactionView(
            UUID id,
            UUID checkoutSessionId,
            String provider,
            String providerPaymentId,
            String providerOrderId,
            long amountPaise,
            long refundedPaise,
            String currency,
            String paymentMethod,
            PaymentStatus status,
            String failureCode,
            String failureReason,
            Instant paidAt,
            Instant createdAt) {}

    public record InvoiceView(
            UUID id,
            UUID paymentTransactionId,
            String invoiceNumber,
            InvoiceStatus status,
            String sellerLegalName,
            String sellerGstin,
            String sellerState,
            String buyerName,
            String buyerGstin,
            String buyerState,
            String lineDescription,
            String sacCode,
            String currency,
            long subtotalPaise,
            int cgstRateBps,
            long cgstPaise,
            int sgstRateBps,
            long sgstPaise,
            int igstRateBps,
            long igstPaise,
            long taxTotalPaise,
            long totalPaise,
            String paymentMethod,
            Instant issuedAt) {}

    public record InvoiceDownloadUrlView(
            String downloadUrl,
            String filename,
            Instant expiresAt) {}

    public record InvoicePdfPayload(String filename, byte[] pdfBytes) {}
}
