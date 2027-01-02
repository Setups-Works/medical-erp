package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.mapstruct.Named;
import org.springframework.stereotype.Component;

/** Decimals as the text the API answers with. */
@Component("inventoryDecimalText")
public class DecimalText {

    /** Without trailing zeros: "12.5". */
    @Named("plain")
    public static String plain(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    /** A percentage with 1 decimal: "12.5". */
    @Named("one")
    public static String one(BigDecimal value) {
        return value == null ? null : value.setScale(1, RoundingMode.HALF_UP).toPlainString();
    }

    /** An amount with 2 decimals: "12.50". */
    @Named("two")
    public static String two(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** With 4 decimals: "12.5000". */
    @Named("four")
    public static String four(BigDecimal value) {
        return value == null ? null : value.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }
}
