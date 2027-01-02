package com.setupsworks.marunthagam.modules.purchase.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.mapstruct.Named;
import org.springframework.stereotype.Component;

/** Decimals as the text the API answers with. */
@Component("purchaseDecimalText")
public class DecimalText {

    /** Without trailing zeros: "12.5". */
    @Named("plain")
    public static String plain(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    /** With the decimals it has: "0.5000". */
    @Named("asIs")
    public static String asIs(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    /** An amount with 2 decimals: "12.50". */
    @Named("two")
    public static String two(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** A quantity with 3 decimals: "12.000". */
    @Named("three")
    public static String three(BigDecimal value) {
        return value == null ? null : value.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    /** Money with 4 decimals: "12.5000". */
    @Named("four")
    public static String four(BigDecimal value) {
        return value == null ? null : value.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }
}
