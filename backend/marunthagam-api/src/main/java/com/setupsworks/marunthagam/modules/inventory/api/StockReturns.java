package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Stock moved by a posted return, written to the ledger in the caller's transaction. The caller checks permission and
 * audits the document.
 */
public interface StockReturns {

    record Line(UUID lineId, UUID batchId, BigDecimal qty) {
    }

    /** Goods going back to a supplier. 409 INVENTORY_INSUFFICIENT_STOCK when a batch no longer holds the quantity. */
    void toSupplier(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId);

    /** Saleable goods coming back from a customer into the batch they were sold from. */
    void fromCustomer(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId);
}
