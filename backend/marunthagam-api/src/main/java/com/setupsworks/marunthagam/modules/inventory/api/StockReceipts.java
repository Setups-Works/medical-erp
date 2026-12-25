package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Stock coming in from a purchase, and its reversal, written to the ledger in the caller's transaction. The caller
 * checks permission and audits the document.
 */
public interface StockReceipts {

    /** Prices are per pack; {@code landedCost} and {@code qty} are per base unit (CALCULATIONS.md section 9). */
    record ReceiptLine(UUID lineId, UUID itemId, String batchNo, LocalDate expiry, BigDecimal mrp, BigDecimal ptr,
            BigDecimal pts, BigDecimal sellingRate, BigDecimal purchaseRate, BigDecimal landedCost, BigDecimal qty) {
    }

    /**
     * Adds each line to its batch (same branch, medicine, batch number, expiry and MRP), creating the batch when new,
     * with one {@code PURCHASE} movement per line. Returns the batch id of each line, in order. 422
     * {@code INVENTORY_ITEM_PROHIBITED} when a line is on the banned and recalled list.
     */
    List<UUID> receive(UUID tenantId, UUID branchId, UUID invoiceId, List<ReceiptLine> lines, UUID userId);

    /**
     * Takes the invoice's stock out again with opposite movements. Refuses (409 INVENTORY_STOCK_ALREADY_USED) when a
     * batch no longer holds what came in.
     */
    void reverse(UUID tenantId, UUID branchId, UUID invoiceId, UUID userId);
}
