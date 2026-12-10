package com.callos.platform.billing;

import static org.assertj.core.api.Assertions.assertThat;

import com.callos.platform.config.BillingProperties;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GstTaxCalculatorAndPdfTest {

    @Test
    void calculatesIntraStateCgstSgstAndInterStateIgstAt18Percent() {
        GstTaxCalculator calc = new GstTaxCalculator(BillingProperties.defaults());

        GstTaxCalculator.TaxBreakdown intra = calc.calculate(49900L, "Maharashtra");
        assertThat(intra.cgstRateBps()).isEqualTo(900);
        assertThat(intra.sgstRateBps()).isEqualTo(900);
        assertThat(intra.igstRateBps()).isZero();
        assertThat(intra.cgstPaise()).isEqualTo(4491L);
        assertThat(intra.sgstPaise()).isEqualTo(4491L);
        assertThat(intra.taxTotalPaise()).isEqualTo(8982L);
        assertThat(intra.totalPaise()).isEqualTo(58882L);

        assertThat(calc.calculate(49900L, "MH").cgstPaise()).isEqualTo(4491L);

        GstTaxCalculator.TaxBreakdown inter = calc.calculate(49900L, "Karnataka");
        assertThat(inter.cgstPaise()).isZero();
        assertThat(inter.sgstPaise()).isZero();
        assertThat(inter.igstRateBps()).isEqualTo(1800);
        assertThat(inter.igstPaise()).isEqualTo(8982L);
        assertThat(inter.totalPaise()).isEqualTo(58882L);
    }

    @Test
    void generatesValidSinglePagePdfWithGstDetails() {
        InvoicePdfGenerator generator = new InvoicePdfGenerator();
        BillingInvoiceEntity invoice = new BillingInvoiceEntity(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "INV-202612-000001",
                "202612",
                1,
                InvoiceStatus.PAID,
                "Shraviq CallOS Technologies Pvt. Ltd.",
                "27AABCS1429B1ZS",
                "Maharashtra",
                "Acme Sales Pvt Ltd",
                "27AAAPL1234C1ZV",
                "Maharashtra",
                "Pune, India",
                "CallOS STARTER Plan (MONTHLY) x 2 seats",
                "998314",
                "INR",
                99800L,
                900,
                8982L,
                900,
                8982L,
                0,
                0L,
                17964L,
                117764L,
                "UPI",
                "invoices/test.pdf",
                Instant.parse("2026-12-10T10:00:00Z"),
                Instant.parse("2026-12-10T10:00:00Z"));

        byte[] pdf = generator.renderInvoicePdf(invoice, "pay_mock_123");
        String ascii = new String(pdf, StandardCharsets.US_ASCII);
        assertThat(ascii).startsWith("%PDF-1.4\n");
        assertThat(ascii).contains("INV-202612-000001");
        assertThat(ascii).contains("27AABCS1429B1ZS");
        assertThat(ascii).contains("27AAAPL1234C1ZV");
        assertThat(ascii).contains("998314");
        assertThat(ascii).contains("INR 1177.64");
        assertThat(ascii).endsWith("%%EOF\n");
    }
}
