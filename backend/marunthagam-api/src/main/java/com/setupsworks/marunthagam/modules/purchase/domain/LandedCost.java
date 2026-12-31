package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Spreads an invoice's freight and other charges over its lines (PUR-06, CALCULATIONS.md section 9): each line takes a
 * share in proportion to its taxable value, floored to the paisa, and the left-over paise go to the largest fractions
 * (earlier line first), so the shares add up to the charges exactly. When every line is free of charge the charges are
 * shared by base units instead. This is the same rule as {@code pricing.api.Allocation.largestRemainder}; purchase
 * cannot call pricing without a module cycle (pricing -> taxation -> purchase), so the few lines are repeated here.
 */
public final class LandedCost {

    private static final BigDecimal PAISA = new BigDecimal("0.01");

    private LandedCost() {
    }

    /** One line's weight: its taxable value and the base units it brings into stock. */
    public record Basis(BigDecimal taxable, BigDecimal units) {
    }

    public static List<BigDecimal> allocate(BigDecimal charges, List<Basis> lines) {
        BigDecimal totalTaxable = lines.stream().map(Basis::taxable).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean byValue = totalTaxable.signum() > 0;
        List<BigDecimal> weights = lines.stream().map(l -> byValue ? l.taxable() : l.units()).toList();
        BigDecimal total = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (charges.signum() == 0 || total.signum() == 0) {
            return lines.stream().map(l -> BigDecimal.ZERO).toList();
        }
        List<BigDecimal> raw = weights.stream()
                .map(w -> charges.multiply(w).divide(total, 8, RoundingMode.HALF_UP)).toList();
        List<BigDecimal> base = new ArrayList<>(raw.stream().map(r -> r.setScale(2, RoundingMode.DOWN)).toList());
        int left = charges.subtract(base.stream().reduce(BigDecimal.ZERO, BigDecimal::add)).movePointRight(2)
                .intValueExact();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.<Integer, BigDecimal>comparing(i -> raw.get(i).subtract(base.get(i))).reversed()
                .thenComparing(Comparator.naturalOrder()));
        for (int i : order) {
            if (left <= 0) {
                break;
            }
            base.set(i, base.get(i).add(PAISA));
            left--;
        }
        return base;
    }
}
