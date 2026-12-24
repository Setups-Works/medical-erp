package com.setupsworks.marunthagam.modules.inventory.api;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.round;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Reorder point and suggested quantity, CALCULATIONS.md section 17. Lead time, safety stock and max come from item / branch settings. */
public final class Reorder {

    private Reorder() {
    }

    public record Result(BigDecimal avgDailySale, BigDecimal reorderPoint, BigDecimal available, BigDecimal suggestedQty) {
    }

    public static Result compute(BigDecimal soldUnits, BigDecimal days, BigDecimal leadTimeDays, BigDecimal safetyStock, BigDecimal maxQty,
            BigDecimal onHand, BigDecimal onOrder, BigDecimal reserved) {
        BigDecimal avg = round(div(soldUnits, days), 4);
        BigDecimal point = avg.multiply(leadTimeDays).add(safetyStock).setScale(0, RoundingMode.CEILING);
        BigDecimal available = onHand.subtract(reserved);
        BigDecimal suggested = BigDecimal.ZERO.max(maxQty.subtract(onHand.add(onOrder).subtract(reserved)));
        return new Result(avg, point, round(available, 0), round(suggested, 0));
    }
}
