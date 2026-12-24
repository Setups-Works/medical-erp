package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.api.SalesBatchHistory;
import com.setupsworks.marunthagam.modules.sales.api.SalesBatchHistory.BatchFilter;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batch-wise sales and traceability (RPT-14): what sold from each batch, and who received a batch (for a recall).
 * Posted invoices only, lines that name a batch only; a batch is medicine + batch number across all branches. Needs
 * {@code reporting.batch.view}. Reads only through {@code sales::api}.
 */
@Service
public class BatchSalesReportService {

    public static final String VIEW = "reporting.batch.view";
    private static final int MIN_SEARCH = 2;
    static final int BATCH_NO_MAX = 40;

    private final SalesBatchHistory history;
    private final PermissionChecker permissions;

    BatchSalesReportService(SalesBatchHistory history, PermissionChecker permissions) {
        this.history = history;
        this.permissions = permissions;
    }

    /** Quantities are exact decimal strings, never floats. */
    @Schema(name = "BatchSalesRow")
    public record BatchRow(UUID itemId, String itemCode, String itemName, String batchNo, LocalDate expiryDate,
            String qty, String freeQty, long invoiceCount, LocalDate lastSoldOn) {
    }

    @Schema(name = "BatchSalesPage")
    public record BatchPage(List<BatchRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "BatchRecipientRow")
    public record RecipientRow(UUID invoiceId, String docNo, LocalDate docDate, String branchName, UUID customerId,
            String customerName, String customerGstin, String qty, String freeQty) {
    }

    @Schema(name = "BatchRecipientPage")
    public record RecipientPage(List<RecipientRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public BatchPage batches(UUID branchId, LocalDate from, LocalDate to, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        checkRange(from, to);
        BatchFilter filter = new BatchFilter(branchId, from, to, search(q));
        long total = history.batchesCount(tenantId, filter);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<BatchRow> rows = offset >= total ? List.of()
                : history.batches(tenantId, filter, (int) offset, size).stream()
                        .map(r -> new BatchRow(r.itemId(), r.itemCode(), r.itemName(), r.batchNo(), r.expiryDate(),
                                qty(r.qty()), qty(r.freeQty()), r.invoiceCount(), r.lastSoldOn()))
                        .toList();
        return new BatchPage(rows, page, size, total, pages(total, size));
    }

    /** Who received one batch of one medicine, newest invoice first. */
    @Transactional(readOnly = true)
    public RecipientPage recipients(UUID itemId, String batchNo, UUID branchId, LocalDate from, LocalDate to, int page,
            int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        checkRange(from, to);
        String batch = batchNo(batchNo);
        BatchFilter filter = new BatchFilter(branchId, from, to, null);
        long total = history.recipientsCount(tenantId, itemId, batch, filter);
        long offset = (long) page * size;
        List<RecipientRow> rows = offset >= total ? List.of()
                : history.recipients(tenantId, itemId, batch, filter, (int) offset, size).stream()
                        .map(r -> new RecipientRow(r.invoiceId(), r.docNo(), r.docDate(), r.branchName(),
                                r.customerId(), r.customerName(), r.customerGstin(), qty(r.qty()), qty(r.freeQty())))
                        .toList();
        return new RecipientPage(rows, page, size, total, pages(total, size));
    }

    /** The batch number as typed, trimmed; 1 to {@value #BATCH_NO_MAX} characters. */
    static String batchNo(String batchNo) {
        String batch = batchNo == null ? "" : batchNo.trim();
        if (batch.isEmpty() || batch.length() > BATCH_NO_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_BATCH_NO_INVALID",
                    "Enter a batch number of 1 to " + BATCH_NO_MAX + " characters.");
        }
        return batch;
    }

    static String qty(BigDecimal v) {
        return v.setScale(4, RoundingMode.UNNECESSARY).toPlainString();
    }

    static void checkRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID",
                    "The From date must be on or before the To date.");
        }
    }

    static String search(String q) {
        String s = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) {
            return null;
        }
        if (s.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return s;
    }

    private static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }
}
