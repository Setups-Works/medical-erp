package com.setupsworks.meno.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Stock a sale may take (INV-03) and taking it. Quantities are in packs (the batch's unit). Selling inserts SALE
 * movements in the caller's transaction; stock never goes below zero.
 */
public interface SaleStock {

    /** {@code unitCost}: what a pack cost the shop (landed, else the purchase rate); null when not recorded. */
    record Batch(UUID id, UUID itemId, String batchNo, LocalDate expiryDate, BigDecimal mrp, BigDecimal sellingRate,
            BigDecimal onHandQty, BigDecimal unitCost) {
    }

    /** {@code reason}: why an earlier-expiry batch was passed over (INV-18), kept on the movement; null otherwise. */
    record Take(UUID lineId, UUID batchId, BigDecimal qty, String reason) {
    }

    /**
     * Sellable batches of the items at the branch, first expiry first: active, in stock, and expiring after
     * {@code lastBlockedDate}.
     */
    List<Batch> sellable(UUID tenantId, UUID branchId, Collection<UUID> itemIds, LocalDate lastBlockedDate);

    /** 409 {@code INVENTORY_STOCK_SHORT} when a batch no longer has the quantity. */
    void sell(UUID tenantId, UUID branchId, UUID invoiceId, List<Take> takes, UUID userId);
}
