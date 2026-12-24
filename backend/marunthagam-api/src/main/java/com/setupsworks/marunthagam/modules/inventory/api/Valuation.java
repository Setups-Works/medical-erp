package com.setupsworks.marunthagam.modules.inventory.api;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.round;

import java.math.BigDecimal;

/** Stock valuation, CALCULATIONS.md section 11. */
public final class Valuation {

    private Valuation() {
    }

    /** Weighted average cost after an inward movement, 4 dp. Free goods come in at zero cost. */
    public static BigDecimal weightedAverage(BigDecimal oldQty, BigDecimal oldAvg, BigDecimal inQty, BigDecimal inCost) {
        return round(div(oldQty.multiply(oldAvg).add(inQty.multiply(inCost)), oldQty.add(inQty)), 4);
    }
}
