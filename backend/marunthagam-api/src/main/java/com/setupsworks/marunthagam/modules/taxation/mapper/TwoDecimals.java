package com.setupsworks.marunthagam.modules.taxation.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Rupees as text with two places; nothing is zero. */
public final class TwoDecimals {

    private TwoDecimals() {
    }

    public static String money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
