package com.callos.platform.billing;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Generates zero-dependency standards-compliant PDF 1.4 GST tax invoices stored privately via
 * {@link com.callos.platform.storage.StoragePort} (BILL-010, BILL-011).
 */
@Component
public class InvoicePdfGenerator {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    public byte[] renderInvoicePdf(BillingInvoiceEntity invoice, String providerPaymentRef) {
        List<String> lines = new ArrayList<>();
        lines.add("SHRAVIQ / CALLOS - TAX INVOICE");
        lines.add("================================================================");
        lines.add("Invoice Number : " + invoice.getInvoiceNumber());
        lines.add("Issued At      : " + DATE_FORMATTER.format(invoice.getIssuedAt()));
        lines.add("Invoice Status : " + invoice.getStatus().name());
        lines.add("SAC Code       : " + invoice.getSacCode());
        lines.add("");
        lines.add("SUPPLIER DETAILS:");
        lines.add("  Legal Name : " + safeAscii(invoice.getSellerLegalName()));
        lines.add("  GSTIN      : " + safeAscii(invoice.getSellerGstin()));
        lines.add("  State      : " + safeAscii(invoice.getSellerState()));
        lines.add("");
        lines.add("BILLED TO:");
        lines.add("  Organization : " + safeAscii(invoice.getBuyerName()));
        lines.add("  Buyer GSTIN  : " + safeAscii(orDash(invoice.getBuyerGstin())));
        lines.add("  State        : " + safeAscii(orDash(invoice.getBuyerState())));
        lines.add("  Address      : " + safeAscii(orDash(invoice.getBuyerAddress())));
        lines.add("");
        lines.add("CHARGES & GST TAX BREAKDOWN (" + invoice.getCurrency() + "):");
        lines.add("----------------------------------------------------------------");
        lines.add("Description    : " + safeAscii(invoice.getLineDescription()));
        lines.add("Subtotal       : " + formatMoney(invoice.getCurrency(), invoice.getSubtotalPaise()));
        if (invoice.getCgstPaise() > 0 || invoice.getSgstPaise() > 0) {
            lines.add("CGST (" + (invoice.getCgstRateBps() / 100.0) + "%)   : "
                    + formatMoney(invoice.getCurrency(), invoice.getCgstPaise()));
            lines.add("SGST (" + (invoice.getSgstRateBps() / 100.0) + "%)   : "
                    + formatMoney(invoice.getCurrency(), invoice.getSgstPaise()));
        }
        if (invoice.getIgstPaise() > 0) {
            lines.add("IGST (" + (invoice.getIgstRateBps() / 100.0) + "%)  : "
                    + formatMoney(invoice.getCurrency(), invoice.getIgstPaise()));
        }
        lines.add("Total Tax      : " + formatMoney(invoice.getCurrency(), invoice.getTaxTotalPaise()));
        lines.add("TOTAL PAID     : " + formatMoney(invoice.getCurrency(), invoice.getTotalPaise()));
        lines.add("----------------------------------------------------------------");
        lines.add("Payment Method : " + safeAscii(orDash(invoice.getPaymentMethod())));
        lines.add("Provider Ref   : " + safeAscii(orDash(providerPaymentRef)));

        return buildSinglePagePdf(lines);
    }

    private static byte[] buildSinglePagePdf(List<String> lines) {
        StringBuilder stream = new StringBuilder();
        stream.append("BT\n/F1 10 Tf\n14 TL\n48 760 Td\n");
        for (int i = 0; i < lines.size(); i++) {
            String escaped = escapePdfText(lines.get(i));
            if (i == 0) {
                stream.append('(').append(escaped).append(") Tj\n");
            } else {
                stream.append("T* (").append(escaped).append(") Tj\n");
            }
        }
        stream.append("ET\n");
        byte[] contentBytes = stream.toString().getBytes(StandardCharsets.US_ASCII);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        writeAscii(out, "%PDF-1.4\n");

        // 1: Catalog
        offsets.add(out.size());
        writeAscii(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        // 2: Pages
        offsets.add(out.size());
        writeAscii(out, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");

        // 3: Page (A4: 595 x 842)
        offsets.add(out.size());
        writeAscii(
                out,
                "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                        + "/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n");

        // 4: Font
        offsets.add(out.size());
        writeAscii(
                out,
                "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>\nendobj\n");

        // 5: Content stream
        offsets.add(out.size());
        writeAscii(out, "5 0 obj\n<< /Length " + contentBytes.length + " >>\nstream\n");
        out.writeBytes(contentBytes);
        writeAscii(out, "endstream\nendobj\n");

        int xrefOffset = out.size();
        writeAscii(out, "xref\n0 " + (offsets.size() + 1) + "\n");
        writeAscii(out, "0000000000 65535 f \n");
        for (int offset : offsets) {
            writeAscii(out, String.format("%010d 00000 n \n", offset));
        }
        writeAscii(
                out,
                "trailer\n<< /Size "
                        + (offsets.size() + 1)
                        + " /Root 1 0 R >>\nstartxref\n"
                        + xrefOffset
                        + "\n%%EOF\n");
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
    }

    private static String escapePdfText(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("(", "\\(")
                .replace(")", "\\)");
    }

    private static String safeAscii(String val) {
        if (val == null) return "-";
        StringBuilder sb = new StringBuilder(val.length());
        for (int i = 0; i < val.length(); i++) {
            char c = val.charAt(i);
            sb.append(c >= 32 && c <= 126 ? c : '?');
        }
        return sb.toString();
    }

    private static String orDash(String val) {
        return (val == null || val.isBlank()) ? "-" : val.trim();
    }

    static String formatMoney(String currency, long minorUnits) {
        return currency + " " + BigDecimal.valueOf(minorUnits, 2).toPlainString();
    }
}
