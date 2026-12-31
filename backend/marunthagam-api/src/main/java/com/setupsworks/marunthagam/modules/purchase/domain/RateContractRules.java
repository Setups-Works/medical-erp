package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * What a rate contract promises against what a purchase line says (PTY-14). Flags, never blocks: the person decides
 * whether the distributor broke the deal. A scheme counts whole slabs only (buy 10 get 1: 25 bought = 2 free).
 */
public final class RateContractRules {

    public static final String RATE_ABOVE = "RATE_ABOVE_CONTRACT";
    public static final String DISCOUNT_BELOW = "DISCOUNT_BELOW_CONTRACT";
    public static final String FREE_BELOW = "FREE_QTY_BELOW_CONTRACT";

    private RateContractRules() {
    }

    public record Terms(BigDecimal agreedRate, BigDecimal discountPct, BigDecimal schemeBuy, BigDecimal schemeFree) {
    }

    public record Deviation(int lineNo, String kind, String expected, String actual) {
    }

    /** Free packs a scheme gives for {@code qty} bought: whole slabs only; zero when there is no scheme. */
    public static BigDecimal freeFor(BigDecimal schemeBuy, BigDecimal schemeFree, BigDecimal qty) {
        if (schemeBuy == null || schemeFree == null || schemeBuy.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return qty.divide(schemeBuy, 0, RoundingMode.DOWN).multiply(schemeFree);
    }

    public static List<Deviation> check(int lineNo, Terms t, BigDecimal rate, BigDecimal discountPct, BigDecimal qty,
            BigDecimal freeQty) {
        List<Deviation> out = new ArrayList<>();
        if (t.agreedRate() != null && rate.compareTo(t.agreedRate()) > 0) {
            out.add(new Deviation(lineNo, RATE_ABOVE, plain(t.agreedRate()), plain(rate)));
        }
        if (t.discountPct() != null && t.discountPct().signum() > 0 && discountPct.compareTo(t.discountPct()) < 0) {
            out.add(new Deviation(lineNo, DISCOUNT_BELOW, plain(t.discountPct()), plain(discountPct)));
        }
        BigDecimal owed = freeFor(t.schemeBuy(), t.schemeFree(), qty);
        if (owed.signum() > 0 && freeQty.compareTo(owed) < 0) {
            out.add(new Deviation(lineNo, FREE_BELOW, plain(owed), plain(freeQty)));
        }
        return out;
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
