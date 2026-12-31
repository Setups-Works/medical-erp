package com.setupsworks.marunthagam.modules.purchase.api;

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

    /**
     * Tenant-wide register (all suppliers, all branches) for the Purchase history report. Every filter is optional.
     * {@code status} null = POSTED and REVERSED; {@code q} (already trimmed, 2+ letters) matches the document number,
     * the supplier's invoice number or the supplier name. Item-wise ignores {@code status} and {@code q}.
     */
    record RegisterFilter(UUID supplierId, UUID branchId, LocalDate from, LocalDate to, String status, String q) {
    }

    /** Posted invoices matching the filter; reversed are never counted (so a REVERSED filter sums to zero). */
    Totals registerTotals(UUID tenantId, RegisterFilter filter);

    long registerCount(UUID tenantId, RegisterFilter filter);

    /** Newest invoice date first. */
    List<RegisterRow> register(UUID tenantId, RegisterFilter filter, int offset, int limit);

    /** Item-wise across suppliers, posted invoices only, biggest taxable amount first. */
    List<ItemTotalRow> itemTotals(UUID tenantId, RegisterFilter filter, int offset, int limit);

    long itemTotalsCount(UUID tenantId, RegisterFilter filter);

    /** Supplier-wise across suppliers, posted invoices only, biggest grand total first. */
    List<SupplierTotalRow> supplierTotals(UUID tenantId, RegisterFilter filter, int offset, int limit);

    long supplierTotalsCount(UUID tenantId, RegisterFilter filter);

    record SupplierTotalRow(UUID supplierId, String supplierName, long invoiceCount, BigDecimal taxable,
            BigDecimal tax, BigDecimal grandTotal, LocalDate lastPurchaseDate) {
    }

    record RegisterRow(UUID id, String docNo, LocalDate docDate, UUID supplierId, String supplierName,
            String supplierInvoiceNo, LocalDate supplierInvoiceDate, String status, String branchName, int lineCount,
            BigDecimal taxable, BigDecimal tax, BigDecimal discount, BigDecimal grandTotal) {
    }

    record ItemTotalRow(UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal freeQty,
            long invoiceCount, BigDecimal taxable) {
    }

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
