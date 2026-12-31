package com.setupsworks.marunthagam.modules.inventory.api;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.round;

import java.math.BigDecimal;
import java.util.List;

/**
 * Stock valuation, CALCULATIONS.md section 11. The reports use the database function {@code stock_unit_cost}; this is the same
 * maths without a database, and both are checked against {@code contracts/test-vectors/inventory/valuation.json}.
 */
public final class Valuation {

    private Valuation() {
    }

    /** Weighted average cost after an inward movement, 4 dp. Free goods come in at zero cost. */
    public static BigDecimal weightedAverage(BigDecimal oldQty, BigDecimal oldAvg, BigDecimal inQty, BigDecimal inCost) {
        return round(div(oldQty.multiply(oldAvg).add(inQty.multiply(inCost)), oldQty.add(inQty)), 4);
    }

    /** A movement of one medicine in one branch, oldest first; {@code cost} is set only when goods come in at a cost. */
    public record Movement(BigDecimal qty, BigDecimal cost) {
    }

    /** What is left, valued at the running weighted average, 4 dp. */
    public static BigDecimal byWeightedAverage(List<Movement> movements) {
        BigDecimal qty = BigDecimal.ZERO;
        BigDecimal avg = BigDecimal.ZERO;
        for (Movement m : movements) {
            if (m.cost() != null) {
                avg = qty.signum() <= 0 ? m.cost() : weightedAverage(qty, avg, m.qty(), m.cost());
            }
            qty = qty.add(m.qty());
        }
        return round(qty.multiply(avg), 4);
    }

    /** What is left is the newest that came in, 4 dp. */
    public static BigDecimal byFifo(List<Movement> movements) {
        BigDecimal left = movements.stream().map(Movement::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal value = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        for (Movement m : movements.reversed()) {
            if (m.cost() != null && left.signum() > 0) {
                BigDecimal take = m.qty().min(left);
                cost = m.cost();
                value = value.add(take.multiply(cost));
                left = left.subtract(take);
            }
        }
        return round(value.add(left.max(BigDecimal.ZERO).multiply(cost)), 4);
    }
}
