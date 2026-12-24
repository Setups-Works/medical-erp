package com.setupsworks.marunthagam.modules.accounting.api;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.round;

import java.math.BigDecimal;

/**
 * TDS on the part of this payment that takes the year's cumulative total above the threshold (CALCULATIONS.md section 16).
 * Section, rate and threshold come from {@code tds_section} for the date, never from code.
 */
public final class Tds {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Tds() {
    }

    public record Result(BigDecimal taxableAboveThreshold, BigDecimal tds) {
    }

    public static Result compute(BigDecimal cumulativeBefore, BigDecimal amount, BigDecimal threshold, BigDecimal ratePct) {
        BigDecimal above = BigDecimal.ZERO.max(cumulativeBefore.add(amount).subtract(threshold.max(cumulativeBefore)));
        return new Result(round(above, 2), round(div(above.multiply(ratePct), HUNDRED), 2));
    }
}
