package com.setupsworks.marunthagam.modules.returns.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.mapstruct.Named;

/** Decimals leave the returns endpoints as text: money with 4 decimals, quantities with 3. */
public final class AmountText {

    private static final int MONEY_SCALE = 4;
    private static final int QTY_SCALE = 3;

    private AmountText() {
    }

    @Named("money")
    public static String money(BigDecimal value) {
        return value == null ? null : value.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    @Named("qty")
    public static String qty(BigDecimal value) {
        return value == null ? null : value.setScale(QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
