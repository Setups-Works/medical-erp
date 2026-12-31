package com.setupsworks.marunthagam.modules.pricing.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Rupees and percentages as decimal text with two places, null staying null. */
public final class TwoDecimals {

    private TwoDecimals() {
    }

    public static String text(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
