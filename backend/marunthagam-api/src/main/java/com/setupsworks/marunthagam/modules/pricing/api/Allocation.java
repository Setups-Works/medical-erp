package com.setupsworks.marunthagam.modules.pricing.api;

import static com.setupsworks.marunthagam.common.money.Decimals.sum;

import com.setupsworks.marunthagam.common.money.Decimals;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Splits an amount across lines, CALCULATIONS.md sections 8 and 9. Twin of {@code largestRemainder} / {@code allocateBillDiscount}. */
public final class Allocation {

    private static final BigDecimal PAISA = new BigDecimal("0.01");

    private Allocation() {
    }

    /** Tie-break when two lines have the same left-over fraction (tenant setting; default: the earlier line). */
    public enum TieBreak { EARLIER_LINE }

    public record BillDiscountShares(List<BigDecimal> shares, BigDecimal sum) {
    }

    /**
     * Floors every share to the paisa, then gives the left-over paise to the largest fractions, so the shares always add
     * up to {@code total} (2 dp) exactly.
     */
    public static List<BigDecimal> largestRemainder(BigDecimal total, List<BigDecimal> weights, TieBreak tie) {
        BigDecimal w = sum(weights);
        if (w.signum() == 0) {
            return weights.stream().map(x -> BigDecimal.ZERO).toList();
        }
        List<BigDecimal> raw = weights.stream().map(x -> Decimals.div(total.multiply(x), w)).toList();
        List<BigDecimal> base = new ArrayList<>(raw.stream().map(r -> r.setScale(2, RoundingMode.DOWN)).toList());
        int left = total.subtract(sum(base)).movePointRight(2).intValueExact();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            order.add(i);
        }
        // Largest fraction first; equal fractions go to the earlier line (the only tie-break defined so far).
        order.sort(Comparator.<Integer, BigDecimal>comparing(i -> raw.get(i).subtract(base.get(i))).reversed().thenComparing(Comparator.naturalOrder()));
        for (int i : order) {
            if (left <= 0) {
                break;
            }
            base.set(i, base.get(i).add(PAISA));
            left--;
        }
        return base;
    }

    /** Bill-level discount allocated to lines in proportion to line amount before tax. */
    public static BillDiscountShares billDiscount(List<BigDecimal> amounts, BigDecimal discount, TieBreak tie) {
        List<BigDecimal> shares = largestRemainder(discount, amounts, tie);
        return new BillDiscountShares(shares, sum(shares));
    }
}
