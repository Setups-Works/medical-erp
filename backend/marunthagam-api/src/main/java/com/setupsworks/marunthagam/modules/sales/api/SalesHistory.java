package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only sales history for other modules (the sales reports in reporting). Only POSTED invoices count: a draft is
 * not a sale yet and a cancelled invoice did not happen. No permission check here; the caller's module does that.
 */
public interface SalesHistory {

    /**
     * Every filter is optional. {@code from} / {@code to} are inclusive dates on the invoice date; {@code q} (already
     * trimmed, 2+ letters) matches the medicine's name or code.
     */
    record ItemFilter(UUID branchId, LocalDate from, LocalDate to, String q) {
    }

    /** One medicine across the filtered posted invoices. {@code taxable} and {@code total} are sums of line values. */
    record ItemSalesRow(UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal freeQty,
            long invoiceCount, BigDecimal taxable, BigDecimal total) {
    }

    /** Medicines that sold, biggest taxable value first, then name. */
    List<ItemSalesRow> itemSales(UUID tenantId, ItemFilter filter, int offset, int limit);

    long itemSalesCount(UUID tenantId, ItemFilter filter);
}
