package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only batch traceability for other modules (batch-wise sales in reporting): what was sold from each batch and
 * who received it. Only POSTED invoices count (a draft is not a sale and a cancelled invoice did not happen), and only
 * lines that name a batch. A batch is identified by medicine + batch number across all branches (a recall does not stop
 * at a branch). No permission check here; the caller's module does that.
 */
public interface SalesBatchHistory {

    /** Every filter is optional. {@code q} (trimmed, 2+ letters) matches the batch number, medicine name or code. */
    record BatchFilter(UUID branchId, LocalDate from, LocalDate to, String q) {
    }

    /** One batch of one medicine across the filtered posted invoices. */
    record BatchSalesRow(UUID itemId, String itemCode, String itemName, String batchNo, LocalDate expiryDate,
            BigDecimal qty, BigDecimal freeQty, long invoiceCount, LocalDate lastSoldOn) {
    }

    /** Batches that sold, latest sale first, then medicine and batch number. */
    List<BatchSalesRow> batches(UUID tenantId, BatchFilter filter, int offset, int limit);

    long batchesCount(UUID tenantId, BatchFilter filter);

    /** The lines of one batch: who received it. {@code branchId}, {@code from}, {@code to} narrow; q is ignored. */
    record RecipientRow(UUID invoiceId, String docNo, LocalDate docDate, String branchName, UUID customerId,
            String customerName, String customerGstin, BigDecimal qty, BigDecimal freeQty) {
    }

    /** Newest invoice first. {@code batchNo} is matched ignoring case. */
    List<RecipientRow> recipients(UUID tenantId, UUID itemId, String batchNo, BatchFilter filter, int offset, int limit);

    long recipientsCount(UUID tenantId, UUID itemId, String batchNo, BatchFilter filter);
}
