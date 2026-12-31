package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Stock leaving for a posted sales invoice; the caller owns the document transaction and audit. */
public interface StockIssues {
    record IssueLine(UUID lineId, UUID batchId, BigDecimal qty) {}

    /**
     * 409 {@code INVENTORY_INSUFFICIENT_STOCK} when a batch does not have the quantity; 422
     * {@code INVENTORY_BATCH_BLOCKED}, {@code INVENTORY_BATCH_EXPIRED} or {@code INVENTORY_ITEM_PROHIBITED} when it may
     * not be sold today, whatever was true when the draft was made.
     */
    void issue(UUID tenantId, UUID branchId, UUID invoiceId, List<IssueLine> lines, UUID userId);
}
