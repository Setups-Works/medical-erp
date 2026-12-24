package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Pure rules of the stock valuation report (INV-10), the builder's, NOT confirmed with the BA: the stock "as on" a date
 * is the ledger replayed up to the end of that pharmacy day (Asia/Kolkata), so a movement at 23:59 that day counts and
 * one a second after midnight does not. Each batch is valued like the stock overview ({@link StockRules#batchValue}).
 * A date after today has no ledger yet and is refused.
 */
public final class ValuationRules {

    /** The only method built: each batch at the cost it came in at. FIFO / weighted average are not built. */
    public static final String METHOD = "BATCH_COST";

    private ValuationRules() {
    }

    /** Movements strictly before this instant belong to the date (it is the start of the next pharmacy day). */
    public static Instant cutoff(LocalDate asOn) {
        return StockRules.startOfDay(asOn.plusDays(1));
    }

    public static boolean inTheFuture(LocalDate asOn, LocalDate today) {
        return asOn.isAfter(today);
    }
}
