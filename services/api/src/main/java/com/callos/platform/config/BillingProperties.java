package com.callos.platform.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for Phase 9 Billing, Razorpay gateway adapter, GST invoicing, and
 * grace-period enforcement ({@code app.billing.*}, BILL-001..015, TBD-014, TBD-015).
 */
@ConfigurationProperties(prefix = "app.billing")
public record BillingProperties(
        String provider,
        String razorpayKeyId,
        String razorpayKeySecret,
        String razorpayWebhookSecret,
        String razorpayBaseUrl,
        String sellerLegalName,
        String sellerGstin,
        String sellerState,
        int trialDays,
        int gracePeriodDays,
        int checkoutTtlSeconds,
        int invoiceUrlTtlSeconds) {

    public BillingProperties {
        provider = (provider == null || provider.isBlank())
                ? "mock"
                : provider.trim().toLowerCase(Locale.ROOT);
        razorpayKeyId = razorpayKeyId == null ? "" : razorpayKeyId.trim();
        razorpayKeySecret = razorpayKeySecret == null ? "" : razorpayKeySecret.trim();
        razorpayWebhookSecret = (razorpayWebhookSecret == null || razorpayWebhookSecret.isBlank())
                ? "local-dev-razorpay-webhook-secret"
                : razorpayWebhookSecret.trim();
        razorpayBaseUrl = (razorpayBaseUrl == null || razorpayBaseUrl.isBlank())
                ? "https://api.razorpay.com/v1"
                : razorpayBaseUrl.trim();
        sellerLegalName = (sellerLegalName == null || sellerLegalName.isBlank())
                ? "Shraviq CallOS Technologies Pvt. Ltd."
                : sellerLegalName.trim();
        sellerGstin = (sellerGstin == null || sellerGstin.isBlank())
                ? "27AABCS1429B1ZS"
                : sellerGstin.trim().toUpperCase(Locale.ROOT);
        sellerState = (sellerState == null || sellerState.isBlank())
                ? "Maharashtra"
                : sellerState.trim();
        trialDays = trialDays <= 0 ? 14 : trialDays;
        gracePeriodDays = gracePeriodDays <= 0 ? 7 : gracePeriodDays;
        checkoutTtlSeconds = checkoutTtlSeconds <= 0 ? 1800 : checkoutTtlSeconds;
        invoiceUrlTtlSeconds = invoiceUrlTtlSeconds <= 0 ? 300 : invoiceUrlTtlSeconds;
    }

    public static BillingProperties defaults() {
        return new BillingProperties(
                "mock",
                "",
                "",
                "test-razorpay-webhook-secret",
                "https://api.razorpay.com/v1",
                "Shraviq CallOS Technologies Pvt. Ltd.",
                "27AABCS1429B1ZS",
                "Maharashtra",
                14,
                7,
                1800,
                300);
    }
}
