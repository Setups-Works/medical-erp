package com.setupsworks.marunthagam.common.money;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Collection;

/**
 * Money and quantity helpers shared by the calculation engines (AGENTS.md rule 5, CALCULATIONS.md section 3):
 * {@link BigDecimal} only, 40 significant digits for divisions, HALF_UP everywhere. This is the Java twin of
 * packages/billing-engine/src/decimal.ts.
 */
public final class Decimals {

    /** Precision of every division; the TypeScript engine uses the same 40 digits. */
    public static final MathContext MC = new MathContext(40, RoundingMode.HALF_UP);

    private Decimals() {
    }

    public static BigDecimal orZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public static BigDecimal round(BigDecimal x, int dp) {
        return x.setScale(dp, RoundingMode.HALF_UP);
    }

    public static BigDecimal div(BigDecimal a, BigDecimal b) {
        return a.divide(b, MC);
    }

    public static BigDecimal sum(Collection<BigDecimal> xs) {
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal x : xs) {
            total = total.add(x);
        }
        return total;
    }

    /** Fixed-point text with {@code dp} places, rounded HALF_UP. Used for JSON, where every number is a string. */
    public static String fixed(BigDecimal x, int dp) {
        return round(x, dp).toPlainString();
    }
}
