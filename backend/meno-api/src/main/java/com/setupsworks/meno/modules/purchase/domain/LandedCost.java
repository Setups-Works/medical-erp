package com.setupsworks.meno.modules.purchase.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Spreads an invoice's freight and other charges over its lines (PUR-06). Each line takes a share in proportion to its
 * taxable value; when every line is free of charge (taxable 0) the charges are shared by base units instead. Shares are
 * rounded to 4 dp and the last line takes the remainder, so the shares always add up to exactly the charges.
 */
public final class LandedCost {

    private static final int SCALE = 4;

    private LandedCost() {
    }

    /** One line's weight: its taxable value and the base units it brings into stock. */
    public record Basis(BigDecimal taxable, BigDecimal units) {
    }

    public static List<BigDecimal> allocate(BigDecimal charges, List<Basis> lines) {
        List<BigDecimal> shares = new ArrayList<>();
        if (lines.isEmpty()) {
            return shares;
        }
        BigDecimal totalTaxable = lines.stream().map(Basis::taxable).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean byValue = totalTaxable.signum() > 0;
        BigDecimal total = byValue ? totalTaxable
                : lines.stream().map(Basis::units).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal given = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            BigDecimal share;
            if (i == lines.size() - 1) {
                share = charges.subtract(given);
            } else if (total.signum() == 0) {
                share = BigDecimal.ZERO;
            } else {
                BigDecimal weight = byValue ? lines.get(i).taxable() : lines.get(i).units();
                share = charges.multiply(weight).divide(total, SCALE, RoundingMode.HALF_UP);
            }
            shares.add(share);
            given = given.add(share);
        }
        return shares;
    }
}
