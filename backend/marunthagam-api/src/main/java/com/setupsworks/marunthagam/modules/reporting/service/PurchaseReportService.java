package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.RegisterFilter;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.Totals;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tenant-wide Purchase history report (/reports/purchase, RPT-03): every supplier's posted and reversed invoices
 * with totals, and the item-wise view. Same visibility rules as the supplier register: drafts never show, reversed
 * invoices are listed but not counted. Read-only; needs {@code reporting.purchase.view}.
 */
@Service
public class PurchaseReportService {

    public static final String VIEW = SupplierPurchaseService.VIEW;
    /** Shortest search text accepted (same as the other list searches). */
    private static final int MIN_SEARCH = 2;

    private final PurchaseHistory history;
    private final PermissionChecker permissions;

    PurchaseReportService(PurchaseHistory history, PermissionChecker permissions) {
        this.history = history;
        this.permissions = permissions;
    }

    /** Posted invoices matching the filters (reversed are not counted). Money is a decimal string, never a float. */
    @Schema(name = "PurchaseReportTotals")
    public record ReportTotals(long invoiceCount, String taxable, String tax, String discount, String grandTotal) {
    }

    @Schema(name = "PurchaseReportInvoiceRow")
    public record ReportInvoiceRow(UUID id, String docNo, LocalDate docDate, UUID supplierId, String supplierName,
            String supplierInvoiceNo, LocalDate supplierInvoiceDate, String status, String branchName, int lineCount,
            String taxable, String tax, String discount, String grandTotal) {
    }

    @Schema(name = "PurchaseReportItemRow")
    public record ReportItemRow(UUID itemId, String itemCode, String itemName, String qty, String freeQty,
            long invoiceCount, String amount) {
    }

    @Schema(name = "PurchaseReportSupplierRow")
    public record ReportSupplierRow(UUID supplierId, String supplierName, long invoiceCount, String taxable,
            String tax, String grandTotal, LocalDate lastPurchaseDate) {
    }

    @Schema(name = "PurchaseReportSupplierPage")
    public record ReportSupplierPage(List<ReportSupplierRow> items, int page, int size, long totalItems,
            int totalPages) {
    }

    @Schema(name = "PurchaseReportInvoicePage")
    public record ReportInvoicePage(ReportTotals totals, List<ReportInvoiceRow> items, int page, int size,
            long totalItems, int totalPages) {
    }

    @Schema(name = "PurchaseReportItemPage")
    public record ReportItemPage(List<ReportItemRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public ReportInvoicePage invoices(UUID supplierId, UUID branchId, LocalDate from, LocalDate to, String status,
            String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        checkRange(from, to);
        RegisterFilter filter = new RegisterFilter(supplierId, branchId, from, to, status(status), search(q));
        Totals t = history.registerTotals(tenantId, filter);
        long total = history.registerCount(tenantId, filter);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<ReportInvoiceRow> rows = offset >= total ? List.of()
                : history.register(tenantId, filter, (int) offset, size).stream().map(PurchaseReportService::row)
                        .toList();
        return new ReportInvoicePage(new ReportTotals(t.invoiceCount(), money(t.taxable()), money(t.tax()),
                money(t.discount()), money(t.grandTotal())), rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public ReportItemPage items(UUID supplierId, UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        checkRange(from, to);
        RegisterFilter filter = new RegisterFilter(supplierId, branchId, from, to, null, null);
        long total = history.itemTotalsCount(tenantId, filter);
        long offset = (long) page * size;
        List<ReportItemRow> rows = offset >= total ? List.of()
                : history.itemTotals(tenantId, filter, (int) offset, size).stream().map(PurchaseReportService::row)
                        .toList();
        return new ReportItemPage(rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public ReportSupplierPage suppliers(UUID branchId, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        checkRange(from, to);
        RegisterFilter filter = new RegisterFilter(null, branchId, from, to, null, null);
        long total = history.supplierTotalsCount(tenantId, filter);
        long offset = (long) page * size;
        List<ReportSupplierRow> rows = offset >= total ? List.of()
                : history.supplierTotals(tenantId, filter, (int) offset, size).stream()
                        .map(r -> new ReportSupplierRow(r.supplierId(), r.supplierName(), r.invoiceCount(),
                                money(r.taxable()), money(r.tax()), money(r.grandTotal()), r.lastPurchaseDate()))
                        .toList();
        return new ReportSupplierPage(rows, page, size, total, pages(total, size));
    }

    private static ReportInvoiceRow row(PurchaseHistory.RegisterRow r) {
        return new ReportInvoiceRow(r.id(), r.docNo(), r.docDate(), r.supplierId(), r.supplierName(),
                r.supplierInvoiceNo(), r.supplierInvoiceDate(), r.status(), r.branchName(), r.lineCount(),
                money(r.taxable()), money(r.tax()), money(r.discount()), money(r.grandTotal()));
    }

    private static ReportItemRow row(PurchaseHistory.ItemTotalRow r) {
        return new ReportItemRow(r.itemId(), r.itemCode(), r.itemName(), r.qty().toPlainString(),
                r.freeQty().toPlainString(), r.invoiceCount(), money(r.taxable()));
    }

    /** numeric(18,4) as the exact decimal string the API sends everywhere ("1050.0000"). */
    static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.UNNECESSARY).toPlainString();
    }

    static void checkRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID",
                    "The From date must be on or before the To date.");
        }
    }

    static String status(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String s = status.trim().toUpperCase(Locale.ROOT);
        if (!s.equals(PurchaseHistory.POSTED) && !s.equals(PurchaseHistory.REVERSED)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_STATUS_INVALID", "Choose Posted or Reversed.");
        }
        return s;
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
