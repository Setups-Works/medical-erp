package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** A held (draft) bill made for another module; the counter recalls and bills it. Needs sales.held.manage. */
public interface DraftBills {

    record Line(UUID itemId, BigDecimal qty) {
    }

    /** {@code key} makes a repeat return the same draft. */
    UUID hold(UUID branchId, String label, String customerName, String notes, List<Line> lines, UUID key);

    /** Discards the draft if the counter has not used it. */
    void discard(UUID id);
}
