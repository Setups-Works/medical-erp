package com.setupsworks.marunthagam.modules.pricing.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Offers and coupons for a counter bill (CRM-05, PRC-15). No permission check: the caller checked that it may bill. */
public interface Offers {

    /**
     * @param packs           what the line sells, in packs
     * @param wholePacks      false for loose units: they get percentages but never count as "buy 2"
     * @param value           the line's amount after the discount typed on it, before tax only when prices are kept without tax
     * @param typedDiscount   a discount was typed on this line, so offers on medicines leave it alone
     */
    record Line(UUID itemId, BigDecimal packs, boolean wholePacks, BigDecimal value, LocalDate expiryDate, boolean typedDiscount) {
    }

    /**
     * @param spentSince  what the customer bought from that day on
     * @param checkLimits false for a bill already handed over offline: what was promised then still counts
     */
    record Ask(UUID tenantId, UUID branchId, UUID partyId, LocalDateTime at, String couponCode, List<Line> lines,
            Function<LocalDate, BigDecimal> spentSince, boolean checkLimits) {
    }

    record Applied(UUID offerId, String name, String couponCode, BigDecimal discount) {
    }

    /** {@code lineDiscounts}: one amount (2 decimals) per asked line. {@code couponProblem}: why the typed code gives nothing, or null. */
    record Outcome(List<BigDecimal> lineDiscounts, List<Applied> applied, String couponProblem) {
    }

    Outcome evaluate(Ask ask);

    /** Keeps what a posted bill used, in the bill's transaction. With {@code checkLimits}, 409 when another bill took the last use meanwhile. */
    void record(Ask ask, UUID invoiceId, LocalDate on, BigDecimal billTotal, List<Applied> applied);
}
