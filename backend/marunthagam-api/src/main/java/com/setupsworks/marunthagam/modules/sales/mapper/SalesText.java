package com.setupsworks.marunthagam.modules.sales.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.mapstruct.Named;

/** How sales amounts are written in answers and in the audit log. */
public final class SalesText {

    private SalesText() {
    }

    /** Money with 2 decimals. */
    @Named("amount")
    public static String amount(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** A quantity or a percent without the zeros at its end. */
    @Named("plain")
    public static String plain(BigDecimal v) {
        return v == null ? null : v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }

    /** As it is stored. */
    @Named("exact")
    public static String exact(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }

    /** A quantity with 3 decimals. */
    @Named("quantity")
    public static String quantity(BigDecimal v) {
        return v == null ? null : v.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    /** An agreed rate or an order amount, with the 4 decimals it is worked out in. */
    @Named("rate")
    public static String rate(BigDecimal v) {
        return v == null ? null : v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }
}
