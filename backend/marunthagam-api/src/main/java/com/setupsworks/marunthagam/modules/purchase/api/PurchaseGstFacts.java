package com.setupsworks.marunthagam.modules.purchase.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only GST facts of purchase invoices for the Invoice validation page (taxation, GST-11): the invoice's own
 * snapshot amounts, the supplier's GSTIN and state, the branch's state and each line's medicine HSN. Nothing is
 * recomputed here: the caller checks the numbers. No permission check: the caller's module does that.
 */
public interface PurchaseGstFacts {

    /**
     * Invoices dated {@code from}..{@code to} (inclusive, on the document date). {@code statuses} empty = every status.
     * {@code branchId} null = all branches. Oldest first; at most {@code limit} rows.
     */
    List<InvoiceFacts> invoices(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses, UUID branchId,
            int limit);

    long count(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses, UUID branchId);

    /** One invoice, or empty for an unknown id or another tenant's. */
    Optional<InvoiceFacts> invoice(UUID tenantId, UUID id);

    record InvoiceFacts(UUID id, String docNo, LocalDate docDate, String supplierInvoiceNo,
            LocalDate supplierInvoiceDate, String status, UUID branchId, String branchName, String branchStateCode,
            UUID supplierId, String supplierName, String supplierGstin, String supplierStateCode,
            BigDecimal taxableTotal, BigDecimal cgstTotal, BigDecimal sgstTotal, BigDecimal igstTotal,
            BigDecimal cessTotal, BigDecimal roundOff, BigDecimal grandTotal, List<LineFacts> lines) {
    }

    /** {@code hsn} is the medicine's HSN today (the line keeps no HSN of its own); null when the medicine has none. */
    record LineFacts(int lineNo, UUID itemId, String itemName, String hsn, BigDecimal taxable, BigDecimal gstRate,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal) {
    }
}
