package com.setupsworks.meno.modules.purchase.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only purchase history of one supplier for other modules (the purchase register in reporting). Drafts never
 * show: a draft is not a purchase yet. Reversed invoices are listed but are not counted in {@link Totals}, items or
 * the item-wise view (a reversed purchase did not happen).
 */
public interface PurchaseHistory {

    /** Invoice statuses the history can list. */
    String POSTED = "POSTED";
    String REVERSED = "REVERSED";

    /** Posted invoices only; {@code from} / {@code to} (inclusive, on the invoice date) may be null. */
    Totals totals(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to);

    /** {@code status} null = POSTED and REVERSED; newest first. */
    List<PurchaseInvoiceRow> invoices(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, String status,
            int offset, int limit);

    long countInvoices(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, String status);

    /** Item-wise: what was bought from the supplier, from posted invoices, biggest taxable value first. */
    List<PurchaseItemRow> items(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, int offset, int limit);

    long countItems(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to);

    record Totals(long invoiceCount, BigDecimal taxable, BigDecimal tax, BigDecimal discount, BigDecimal grandTotal) {
    }

    record PurchaseInvoiceRow(UUID id, String docNo, LocalDate docDate, String supplierInvoiceNo,
            LocalDate supplierInvoiceDate, String status, String branchName, int lineCount, BigDecimal taxable,
            BigDecimal tax, BigDecimal grandTotal) {
    }

    record PurchaseItemRow(UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal freeQty,
            long invoiceCount, BigDecimal taxable, BigDecimal tax, BigDecimal total, LocalDate lastPurchaseDate) {
    }
}
