package com.setupsworks.marunthagam.modules.sales.domain;

/**
 * Where a held bill is. HELD is waiting at the counter; DISCARDED was set aside for good (kept on record); RESUMED is
 * set by the POS screen when it turns the bill into a real one (not built yet: nothing writes it today).
 */
public enum HeldBillStatus {
    HELD, DISCARDED, RESUMED;

    public boolean canDiscard() {
        return this == HELD;
    }
}
