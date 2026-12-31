package com.setupsworks.marunthagam.modules.pricing.api;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.round;

import java.math.BigDecimal;
import java.util.List;

/**
 * Landed cost, CALCULATIONS.md section 9: freight shared by taxable value, plus non-claimable tax, over billed + free
 * units. Lives in pricing (not purchase, as BACKEND_IMPLEMENTATION.md first sketched) because it needs {@link Allocation}
 * and purchase may not depend on pricing without a module cycle (pricing -> taxation -> purchase).
 */
public final class LandedCost {

    private LandedCost() {
    }

    public record LineInput(BigDecimal taxable, BigDecimal billedQty, BigDecimal freeQty, BigDecimal nonClaimableTax) {
    }

    public record LineResult(BigDecimal freightShare, BigDecimal landedValue, BigDecimal landedCostPerUnit) {
    }

    public static List<LineResult> compute(List<LineInput> lines, BigDecimal freight, Allocation.TieBreak tie) {
        List<BigDecimal> shares = freight.signum() == 0
                ? lines.stream().map(l -> BigDecimal.ZERO).toList()
                : Allocation.largestRemainder(freight, lines.stream().map(LineInput::taxable).toList(), tie);
        List<LineResult> out = new java.util.ArrayList<>();
        for (int k = 0; k < lines.size(); k++) {
            LineInput l = lines.get(k);
            BigDecimal value = l.taxable().add(shares.get(k)).add(l.nonClaimableTax());
            out.add(new LineResult(shares.get(k), value, round(div(value, l.billedQty().add(l.freeQty())), 4)));
        }
        return out;
    }
}
