package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** How much a purchase rate moved against the purchase before it. */
public final class PriceChange {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private PriceChange() {
    }

    /** In percent with 4 decimals; null when there is no earlier rate to compare with. */
    public static BigDecimal percent(BigDecimal previous, BigDecimal rate) {
        return previous == null || previous.signum() == 0 ? null : rate.subtract(previous)
                .divide(previous, 4, RoundingMode.HALF_UP).multiply(HUNDRED).setScale(4, RoundingMode.HALF_UP);
    }
}
