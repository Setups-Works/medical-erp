package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.regex.Pattern;

/**
 * Rules of a free-quantity scheme ("buy 10, get 1 free"), pure so they are unit tested without a database.
 *
 * <p><b>Builder's rules, not confirmed with the BA (Hub #1126, Prakalya to confirm):</b> quantities are above 0 and
 * below 100000 with up to 3 decimals (a half scheme "10 + 0.5" is a free quantity of 0.5 loose units); free quantity
 * counts whole slabs only, {@code floor(billed / buy) x free}, so 25 billed under 10 + 1 gives 2 free; two active
 * schemes of one medicine may not overlap in use and dates. The calculation is here for the invoice pages to come; no
 * invoice reads it yet, and it does not decide GST on free goods.
 */
public final class FreeQtyRules {

    /** Same as the column (numeric(14,3)) and its CHECK; the TS schema uses the same pattern and message. */
    public static final String QTY_PATTERN = "^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$";
    public static final String QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
    public static final int NOTES_MAX = 200;
    public static final int QTY_SCALE = 3;

    private static final Pattern QTY = Pattern.compile(QTY_PATTERN);

    private FreeQtyRules() {
    }

    /** The quantity in the text, or null when it is not a valid scheme quantity (blank, 0, too big, too precise). */
    public static BigDecimal quantity(String text) {
        if (text == null || !QTY.matcher(text.trim()).matches()) {
            return null;
        }
        BigDecimal v = new BigDecimal(text.trim());
        return v.signum() > 0 ? v.setScale(QTY_SCALE, RoundingMode.UNNECESSARY) : null;
    }

    /** Free quantity earned for a billed quantity: whole slabs only. */
    public static BigDecimal freeFor(BigDecimal billed, BigDecimal buyQty, BigDecimal freeQty) {
        if (billed == null || billed.signum() <= 0) {
            return BigDecimal.ZERO.setScale(QTY_SCALE);
        }
        BigDecimal slabs = billed.divide(buyQty, 0, RoundingMode.FLOOR);
        return slabs.multiply(freeQty).setScale(QTY_SCALE, RoundingMode.UNNECESSARY);
    }

    /** Where a scheme stands on {@code today}. */
    public static SchemeState state(boolean active, LocalDate validFrom, LocalDate validTo, LocalDate today) {
        if (!active) {
            return SchemeState.OFF;
        }
        if (validFrom.isAfter(today)) {
            return SchemeState.UPCOMING;
        }
        return validTo != null && validTo.isBefore(today) ? SchemeState.ENDED : SchemeState.CURRENT;
    }

    /** Two date ranges overlap; a null end is open. */
    public static boolean datesOverlap(LocalDate fromA, LocalDate toA, LocalDate fromB, LocalDate toB) {
        return (toB == null || !fromA.isAfter(toB)) && (toA == null || !fromB.isAfter(toA));
    }

    /** Quantity as text without trailing zeros of the fraction: 10.000 -> "10", 0.500 -> "0.5". */
    public static String text(BigDecimal qty) {
        BigDecimal s = qty.stripTrailingZeros();
        return (s.scale() < 0 ? s.setScale(0) : s).toPlainString();
    }
}
