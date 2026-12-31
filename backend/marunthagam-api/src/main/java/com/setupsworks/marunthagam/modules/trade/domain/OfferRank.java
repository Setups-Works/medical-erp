package com.setupsworks.marunthagam.modules.trade.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;

/**
 * Which distributor's offer is best for a quantity (PUR-18). One that can't be ordered comes last, then one that is known
 * to be short of stock; among the rest the lowest cost per pack received wins, free packs included. Stock nobody told us
 * about is not held against an offer.
 */
public record OfferRank(boolean orderable, boolean shortOfStock, BigDecimal unitCost, String name) implements Comparable<OfferRank> {

    private static final int SCALE = 4;
    private static final Comparator<OfferRank> ORDER = Comparator.comparing((OfferRank r) -> !r.orderable)
            .thenComparing(r -> r.shortOfStock)
            .thenComparing(r -> r.unitCost, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(r -> r.name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

    /** What each pack received costs before GST: the amount spread over the packs paid for and the free ones. */
    public static BigDecimal unitCost(BigDecimal amount, BigDecimal qty, BigDecimal freeQty) {
        return amount.divide(qty.add(freeQty), SCALE, RoundingMode.HALF_UP);
    }

    /** Free packs of a "buy n get m" scheme, whole slabs only. */
    public static BigDecimal freeFor(BigDecimal qty, BigDecimal buy, BigDecimal free) {
        return buy == null || free == null || qty == null ? BigDecimal.ZERO
                : qty.divideToIntegralValue(buy).multiply(free);
    }

    @Override
    public int compareTo(OfferRank other) {
        return ORDER.compare(this, other);
    }
}
