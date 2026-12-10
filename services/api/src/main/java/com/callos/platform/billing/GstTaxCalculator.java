package com.callos.platform.billing;

import com.callos.platform.config.BillingProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Computes Indian 18% GST added on top of subtotal using integer paise precision (`HALF_UP`),
 * splitting CGST 9% + SGST 9% intra-state vs IGST 18% inter-state (BILL-010, TBD-014).
 */
@Component
public class GstTaxCalculator {

    private static final BigDecimal NINE_PERCENT = new BigDecimal("0.09");
    private static final BigDecimal EIGHTEEN_PERCENT = new BigDecimal("0.18");

    private final BillingProperties properties;

    public GstTaxCalculator(BillingProperties properties) {
        this.properties = properties;
    }

    public TaxBreakdown calculate(long subtotalPaise, String buyerState) {
        if (subtotalPaise <= 0) {
            return new TaxBreakdown(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        boolean intraState = isSameStateAsSeller(buyerState, properties.sellerState());
        BigDecimal subtotalBd = BigDecimal.valueOf(subtotalPaise);

        if (intraState) {
            long cgst = subtotalBd.multiply(NINE_PERCENT)
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact();
            long sgst = subtotalBd.multiply(NINE_PERCENT)
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact();
            long taxTotal = cgst + sgst;
            return new TaxBreakdown(
                    subtotalPaise,
                    900,
                    cgst,
                    900,
                    sgst,
                    0,
                    0,
                    taxTotal,
                    subtotalPaise + taxTotal);
        }

        long igst = subtotalBd.multiply(EIGHTEEN_PERCENT)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        return new TaxBreakdown(
                subtotalPaise,
                0,
                0,
                0,
                0,
                1800,
                igst,
                igst,
                subtotalPaise + igst);
    }

    static boolean isSameStateAsSeller(String buyerState, String sellerState) {
        String normalizedBuyer = normalizeState(buyerState);
        String normalizedSeller = normalizeState(sellerState);
        if (normalizedBuyer.isEmpty() || normalizedSeller.isEmpty()) {
            return false;
        }
        return normalizedBuyer.equals(normalizedSeller);
    }

    private static String normalizeState(String state) {
        if (state == null) {
            return "";
        }
        String trimmed = state.trim().toLowerCase(Locale.ROOT);
        if (trimmed.equals("mh")) {
            return "maharashtra";
        }
        if (trimmed.equals("ka")) {
            return "karnataka";
        }
        if (trimmed.equals("dl")) {
            return "delhi";
        }
        return trimmed;
    }

    public record TaxBreakdown(
            long subtotalPaise,
            int cgstRateBps,
            long cgstPaise,
            int sgstRateBps,
            long sgstPaise,
            int igstRateBps,
            long igstPaise,
            long taxTotalPaise,
            long totalPaise) {}
}
