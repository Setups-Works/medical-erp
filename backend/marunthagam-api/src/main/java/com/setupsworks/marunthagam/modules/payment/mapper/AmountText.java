package com.setupsworks.marunthagam.modules.payment.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.common.money.Decimals;

import org.mapstruct.Named;

/** Money as decimal text; null stays null. */
public final class AmountText {

    private AmountText() {
    }

    /** With 4 decimals, as the ledgers keep it. */
    @Named("fourDecimals")
    public static String four(BigDecimal v) {
        return v == null ? null : Decimals.fixed(v, 4);
    }

    /** With 2 decimals, as a person reads it. */
    @Named("twoDecimals")
    public static String two(BigDecimal v) {
        return v == null ? null : Decimals.fixed(v, 2);
    }
}
