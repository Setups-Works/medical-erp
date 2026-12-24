package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** What a reorder suggestion needs from stock, for one branch. The caller checks permission. */
public interface ReorderFacts {

    /** {@code onHand} leaves out batches that expired before {@code today}; levels are null when none is set. */
    record ItemStock(BigDecimal onHand, BigDecimal minQty, BigDecimal maxQty, BigDecimal reorderQty) {
    }

    /** Every medicine with stock or a level in the branch. */
    Map<UUID, ItemStock> stockAndLevels(UUID tenantId, UUID branchId, LocalDate today);
}
