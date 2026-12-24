package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory.ItemFilter;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales reports (RPT-02). Today item-wise sales: how each medicine sold across posted invoices, biggest taxable value
 * first. Cancelled and draft invoices never count. Needs {@code reporting.sales.view}. Reads only through
 * {@code sales::api}.
 */
@Service
public class SalesReportService {

    public static final String VIEW = "reporting.sales.view";
    /** Shortest search text accepted (same as the other list searches). */
    private static final int MIN_SEARCH = 2;

    private final SalesHistory history;
    private final PermissionChecker permissions;

    SalesReportService(SalesHistory history, PermissionChecker permissions) {
        this.history = history;
        this.permissions = permissions;
    }

    /** Money and quantities are exact decimal strings, never floats. */
    @Schema(name = "SalesReportItemRow")
    public record ItemRow(UUID itemId, String itemCode, String itemName, String qty, String freeQty, long invoiceCount,
            String taxable, String total) {
    }

    @Schema(name = "SalesReportItemPage")
    public record ItemPage(List<ItemRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public ItemPage items(UUID branchId, LocalDate from, LocalDate to, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        ItemFilter filter = filter(branchId, from, to, q);
        long total = history.itemSalesCount(tenantId, filter);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<ItemRow> rows = offset >= total ? List.of()
                : history.itemSales(tenantId, filter, (int) offset, size).stream()
                        .map(r -> new ItemRow(r.itemId(), r.itemCode(), r.itemName(), r.qty().toPlainString(),
                                r.freeQty().toPlainString(), r.invoiceCount(), money(r.taxable()), money(r.total())))
                        .toList();
        return new ItemPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    static ItemFilter filter(UUID branchId, LocalDate from, LocalDate to, String q) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID",
                    "The From date must be on or before the To date.");
        }
        return new ItemFilter(branchId, from, to, search(q));
    }

    /** numeric(18,4) as the exact decimal string the API sends everywhere ("1050.0000"). */
    static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.UNNECESSARY).toPlainString();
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
}
