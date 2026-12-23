package com.setupsworks.meno.modules.inventory.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Stock moving because of a posted return, written to the ledger in the caller's transaction. The caller checks
 * permission and audits the document.
 */
public interface ReturnStock {

    /** {@code qty} is in the batch's stock unit and above 0. */
    record Line(UUID lineId, UUID batchId, BigDecimal qty) {
    }

    /** Puts goods a customer brought back into their batches, one {@code SALES_RETURN} movement per line. */
    void takeBack(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId);

    /**
     * Takes goods going back to a supplier out of their batches, one {@code PURCHASE_RETURN} movement per line.
     * Refuses (409 INVENTORY_STOCK_SHORT) when a batch no longer holds the quantity.
     */
    void sendBack(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId);
}
