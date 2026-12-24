package com.setupsworks.marunthagam.modules.trade.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Line values before GST, rounded like the sales order they become (CALCULATIONS.md section 3: 4 decimals, half up). */
public final class TradeMaths {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int SCALE = 4;

    private TradeMaths() {
    }

    /** What one unit costs after the discount: the rate on the retailer's purchase order. */
    public static BigDecimal netRate(BigDecimal rate, BigDecimal discountPct) {
        return amount(BigDecimal.ONE, rate, discountPct);
    }

    public static BigDecimal amount(BigDecimal qty, BigDecimal rate, BigDecimal discountPct) {
        return qty.multiply(rate).multiply(HUNDRED.subtract(discountPct)).divide(HUNDRED, SCALE, RoundingMode.HALF_UP);
    }

    public static String plain(BigDecimal v) {
        return v == null ? null : v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }

    public static String money(BigDecimal v) {
        return v == null ? null : v.setScale(SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
