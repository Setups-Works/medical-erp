package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;

/** Pure rules of the stock reconciliation (INV-12): a batch drifts when its cached balance is not its ledger sum. */
public final class ReconciliationRules {

    public static final String CLEAN = "CLEAN";
    public static final String DRIFT = "DRIFT";

    private ReconciliationRules() {
    }

    /** Numeric comparison, so 5 and 5.0000 are the same quantity. */
    public static boolean drifts(BigDecimal balanceQty, BigDecimal ledgerQty) {
        return balanceQty.compareTo(ledgerQty) != 0;
    }

    /** balance minus ledger: positive means the cache holds more than the ledger explains. */
    public static BigDecimal difference(BigDecimal balanceQty, BigDecimal ledgerQty) {
        return balanceQty.subtract(ledgerQty);
    }

    public static String status(long driftCount) {
        return driftCount == 0 ? CLEAN : DRIFT;
    }
}
