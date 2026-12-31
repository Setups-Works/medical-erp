package com.setupsworks.marunthagam.modules.pricing.api;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.round;

import java.math.BigDecimal;

/** Margin on sale value and mark-up on cost, CALCULATIONS.md section 10. Percentages at 2 dp. */
public final class Margin {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Margin() {
    }

    public record Result(BigDecimal marginPct, BigDecimal markupPct) {
    }

    public static Result compute(BigDecimal saleExGst, BigDecimal cost) {
        BigDecimal profit = saleExGst.subtract(cost);
        return new Result(round(div(profit, saleExGst).multiply(HUNDRED), 2), round(div(profit, cost).multiply(HUNDRED), 2));
    }
}
