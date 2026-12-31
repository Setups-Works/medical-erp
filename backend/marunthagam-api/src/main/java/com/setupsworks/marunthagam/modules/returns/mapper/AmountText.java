package com.setupsworks.marunthagam.modules.returns.mapper;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.mapstruct.Named;

/**
 * Decimals leave the returns endpoints as text: money with 4 decimals, quantities with 3. Rate notes
 * show money with 2 decimals, and replacements show a quantity without trailing zeros.
 */
public final class AmountText {

    private static final int MONEY_SCALE = 4;
    private static final int RUPEES_SCALE = 2;
    private static final int QTY_SCALE = 3;

    private AmountText() {
    }

    @Named("money")
    public static String money(BigDecimal value) {
        return value == null ? null : value.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    @Named("rupees")
    public static String rupees(BigDecimal value) {
        return value == null ? null : value.setScale(RUPEES_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    @Named("plain")
    public static String plain(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    @Named("qty")
    public static String qty(BigDecimal value) {
        return value == null ? null : value.setScale(QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
