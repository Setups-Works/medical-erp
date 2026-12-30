package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;

/** The prices of one batch after an MRP revision. No rate stays above the new MRP. No Spring, no database. */
public record MrpChange(BigDecimal mrp, BigDecimal ptr, BigDecimal pts, BigDecimal sellingRate) {

    /** A PTR or PTS that was not given stays as it is, held to the new MRP; the shop's own selling rate is held the same way. */
    public static MrpChange of(BigDecimal newMrp, BigDecimal newPtr, BigDecimal newPts, BigDecimal ptr, BigDecimal pts, BigDecimal sellingRate) {
        BigDecimal nextPtr = newPtr != null ? newPtr : capped(ptr, newMrp);
        BigDecimal nextPts = newPts != null ? newPts : capped(pts, nextPtr == null ? newMrp : nextPtr);
        return new MrpChange(newMrp, nextPtr, nextPts, capped(sellingRate, newMrp));
    }

    private static BigDecimal capped(BigDecimal value, BigDecimal most) {
        return value == null ? null : value.min(most);
    }
}
