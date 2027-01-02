package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.modules.inventory.dto.request.LowStockView;

/**
 * Pure rules of reorder levels and the Low stock list (INV-06), unit tested without a database. The builder's
 * rules, NOT confirmed with the BA:
 * <ul>
 * <li>State: OUT when nothing is on hand, LOW when 0 &lt; on hand &lt;= minimum, otherwise OK.</li>
 * <li>Suggested order quantity (LOW / OUT rows only): CALCULATIONS.md section 17 gives
 * {@code max(0, max_qty - on_hand)} (on order and reserved are not built, so they count as 0); that is used whenever
 * a maximum is set. With no maximum the fixed {@code reorder_qty} is used; with neither there is no suggestion.</li>
 * <li>A level has minimum &gt;= 0; maximum, when set, &gt;= minimum; reorder quantity, when set, &gt; 0.</li>
 * </ul>
 * The SQL that filters the list repeats the state test (it must filter and count in the database); the integration
 * tests cover both so they cannot drift apart.
 */
public final class ReorderRules {

    /** Up to 14 digits and 4 decimals (numeric(18,4)), no sign, no exponent. */
    private static final Pattern QTY = Pattern.compile("[0-9]{1,14}(\\.[0-9]{1,4})?");

    private ReorderRules() {
    }

    /** A non-negative quantity as a 4-decimal number, or empty when the text is not a plain decimal of that shape. */
    public static Optional<BigDecimal> parseQty(String text) {
        if (text == null || !QTY.matcher(text).matches()) {
            return Optional.empty();
        }
        return Optional.of(new BigDecimal(text).setScale(StockRules.MONEY_SCALE, RoundingMode.UNNECESSARY));
    }

    public static LowStockState state(BigDecimal onHand, BigDecimal minQty) {
        if (onHand.signum() <= 0) {
            return LowStockState.OUT;
        }
        return onHand.compareTo(minQty) <= 0 ? LowStockState.LOW : LowStockState.OK;
    }

    /** The quantity to order, or null for a healthy row or when the level gives no basis for one. */
    public static BigDecimal suggestedOrderQty(LowStockState state, BigDecimal onHand, BigDecimal maxQty,
            BigDecimal reorderQty) {
        if (state == LowStockState.OK) {
            return null;
        }
        if (maxQty != null) {
            return maxQty.subtract(onHand).max(BigDecimal.ZERO).setScale(StockRules.MONEY_SCALE, RoundingMode.HALF_UP);
        }
        return reorderQty;
    }

    public static boolean maxFitsMin(BigDecimal minQty, BigDecimal maxQty) {
        return maxQty == null || maxQty.compareTo(minQty) >= 0;
    }

    public static boolean reorderQtyPositive(BigDecimal reorderQty) {
        return reorderQty == null || reorderQty.signum() > 0;
    }

    /** Does this view show a row in this state? */
    public static boolean shows(LowStockView view, LowStockState state) {
        return switch (view) {
            case ALL -> true;
            case OUT -> state == LowStockState.OUT;
            case LOW -> state != LowStockState.OK;
        };
    }
}
