package com.callos.platform.api.v1;

import com.callos.platform.billing.BillingCycle;
import com.callos.platform.billing.BillingService;
import com.callos.platform.billing.BillingService.BillingOverviewResponse;
import com.callos.platform.billing.BillingService.CheckoutSessionView;
import com.callos.platform.billing.BillingService.CreateCheckoutCommand;
import com.callos.platform.billing.BillingService.InvoiceDownloadUrlView;
import com.callos.platform.billing.BillingService.InvoicePdfPayload;
import com.callos.platform.billing.BillingService.InvoiceView;
import com.callos.platform.billing.BillingService.PaymentTransactionView;
import com.callos.platform.billing.BillingService.SubscriptionView;
import com.callos.platform.billing.BillingService.WebhookProcessResult;
import com.callos.platform.billing.CheckoutType;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Subscription entitlements, checkout session creation, HMAC-verified payment callbacks,
 * payment history, and authenticated GST invoice PDF downloads (BILL-001..015).
 */
@RestController
@RequestMapping("/api/v1/billing")
@Tag(name = "Billing", description = "Subscriptions, Razorpay/mock checkouts, GST invoices, and verified webhooks")
public class BillingController {

    private final BillingService billingService;
    private final AuthorizationService authorizationService;

    public BillingController(
            BillingService billingService, AuthorizationService authorizationService) {
        this.billingService = billingService;
        this.authorizationService = authorizationService;
    }

    @GetMapping("/subscription")
    @Operation(summary = "Get active subscription, entitlements, usage, plans, and capacity add-ons")
    public BillingOverviewResponse getSubscriptionOverview() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return billingService.getOverview(principal);
    }

    @PostMapping("/checkout")
    @Operation(summary = "Create a gateway checkout order (never activates paid entitlements prematurely)")
    public ResponseEntity<CheckoutSessionView> createCheckout(
            @Valid @RequestBody CreateCheckoutRequest request, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        CheckoutSessionView session = billingService.createCheckoutSession(
                principal,
                new CreateCheckoutCommand(
                        request.checkoutType(),
                        request.planCode(),
                        request.billingCycle(),
                        request.seatCount(),
                        request.addonCode(),
                        request.quantity()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(session);
    }

    @PostMapping("/subscription/cancel")
    @Operation(summary = "Cancel subscription cleanly at period end (BILL-015)")
    public SubscriptionView cancelSubscription(
            @RequestBody(required = false) CancelSubscriptionRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return billingService.cancelSubscription(
                principal,
                request != null ? request.reason() : null,
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @GetMapping("/payments")
    @Operation(summary = "List billing payment transactions and refund states (BILL-009)")
    public List<PaymentTransactionView> listPayments() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return billingService.listPayments(principal);
    }

    @GetMapping("/invoices")
    @Operation(summary = "List sequential GST-aware invoices (BILL-010)")
    public List<InvoiceView> listInvoices() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return billingService.listInvoices(principal);
    }

    @PostMapping("/invoices/{invoiceId}/download-url")
    @Operation(summary = "Issue short-lived authenticated download token for GST invoice PDF (BILL-011/012)")
    public InvoiceDownloadUrlView issueInvoiceDownloadUrl(
            @PathVariable("invoiceId") UUID invoiceId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return billingService.createInvoiceDownloadUrl(
                principal, invoiceId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @GetMapping("/invoices/{invoiceId}/download")
    @Operation(summary = "Download tenant-scoped GST invoice PDF using expiring token")
    public ResponseEntity<byte[]> downloadInvoicePdf(
            @PathVariable("invoiceId") UUID invoiceId,
            @RequestParam("token") String token,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        InvoicePdfPayload payload = billingService.downloadInvoicePdf(
                principal, invoiceId, token, ClientRequestMetadata.extractIp(httpRequest));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setCacheControl(CacheControl.noStore());
        headers.setContentDisposition(
                ContentDisposition.inline().filename(payload.filename()).build());
        return new ResponseEntity<>(payload.pdfBytes(), headers, HttpStatus.OK);
    }

    @PostMapping("/webhooks/gateway")
    @Operation(summary = "Server-side HMAC-verified idempotent payment provider webhook (BILL-007, BILL-008)")
    public WebhookProcessResult handlePaymentWebhook(
            @RequestHeader(name = "X-Razorpay-Signature", required = false) String razorpaySignature,
            @RequestHeader(name = "X-Billing-Signature", required = false) String billingSignature,
            @RequestBody String rawPayload,
            HttpServletRequest httpRequest) {
        String sig = (razorpaySignature != null && !razorpaySignature.isBlank())
                ? razorpaySignature
                : billingSignature;
        return billingService.processWebhook(
                sig, rawPayload, ClientRequestMetadata.extractIp(httpRequest));
    }

    public record CreateCheckoutRequest(
            @NotNull CheckoutType checkoutType,
            @Size(max = 40) String planCode,
            BillingCycle billingCycle,
            @Min(1) @Max(1000) Integer seatCount,
            @Size(max = 48) String addonCode,
            @Min(1) @Max(50) Integer quantity) {}

    public record CancelSubscriptionRequest(@Size(max = 255) String reason) {}
}
