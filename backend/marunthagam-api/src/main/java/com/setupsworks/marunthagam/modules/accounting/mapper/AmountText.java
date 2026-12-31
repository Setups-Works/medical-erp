package com.setupsworks.marunthagam.modules.accounting.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.dto.response.BalanceResponse;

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

    /** As it is kept. */
    @Named("plain")
    public static String plain(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }

    /** Without zeros at the end: a rate or a percent. */
    @Named("shortest")
    public static String shortest(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    /** The amount when the entry is a debit, else null. */
    public static String debit(String side, BigDecimal amount) {
        return "DR".equals(side) ? two(amount) : null;
    }

    /** The amount when the entry is a credit, else null. */
    public static String credit(String side, BigDecimal amount) {
        return "CR".equals(side) ? two(amount) : null;
    }

    /** Null for 0. */
    public static String side(BigDecimal signed) {
        return signed.signum() == 0 ? null : signed.signum() > 0 ? "DR" : "CR";
    }

    /** A quantity, with 3 decimals. */
    @Named("threeDecimals")
    public static String three(BigDecimal v) {
        return v == null ? null : Decimals.fixed(v, 3);
    }

    /** An amount and its side; {@code signed} is Dr positive. */
    @Named("balance")
    public static BalanceResponse balance(BigDecimal signed) {
        return new BalanceResponse(two(signed.abs()), side(signed));
    }
}
