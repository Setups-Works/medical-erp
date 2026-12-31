package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * The arithmetic of margin price rules (PRC-03), pure functions on BigDecimal: rates at 4 decimals, half up (CALCULATIONS.md). MRP less a percent
 * (PTR = MRP - 20%) or cost plus a percent; a rate is never above the MRP when the MRP is known.
 */
public final class PriceRuleMaths {

    public static final String MRP_LESS_PCT = "MRP_LESS_PCT";
    public static final String COST_PLUS_PCT = "COST_PLUS_PCT";
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private PriceRuleMaths() {
    }

    /** The rate, or empty when the rule needs a fact that is missing (the MRP, or the cost) or gives nothing above zero. */
    public static Optional<BigDecimal> rate(String kind, BigDecimal pct, BigDecimal mrp, BigDecimal cost) {
        BigDecimal rate;
        if (MRP_LESS_PCT.equals(kind)) {
            if (mrp == null || mrp.signum() <= 0) {
                return Optional.empty();
            }
            rate = mrp.multiply(HUNDRED.subtract(pct)).divide(HUNDRED, 4, RoundingMode.HALF_UP);
        } else if (COST_PLUS_PCT.equals(kind)) {
            if (cost == null || cost.signum() <= 0) {
                return Optional.empty();
            }
            rate = cost.multiply(HUNDRED.add(pct)).divide(HUNDRED, 4, RoundingMode.HALF_UP);
            if (mrp != null && mrp.signum() > 0 && rate.compareTo(mrp) > 0) {
                rate = mrp.setScale(4, RoundingMode.HALF_UP);
            }
        } else {
            return Optional.empty();
        }
        return rate.signum() > 0 ? Optional.of(rate) : Optional.empty();
    }

    /** How specific a rule is: a rule for one medicine beats one for a manufacturer, which beats one for everything. */
    public static int specificity(String scopeType) {
        return switch (scopeType) {
            case "ITEM" -> 3;
            case "MANUFACTURER" -> 2;
            default -> 1;
        };
    }
}
