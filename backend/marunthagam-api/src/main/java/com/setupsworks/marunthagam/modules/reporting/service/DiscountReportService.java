package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.api.SalesDiscountHistory;
import com.setupsworks.marunthagam.modules.sales.api.SalesDiscountHistory.DiscountFilter;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Discount report (RPT-15): how much discount was given, by medicine and by the user who made the bill. Posted
 * invoices only, discounted rows only, biggest first. Needs {@code reporting.discount.view}. Reads only through
 * {@code sales::api}. There is no discount "reason" on a bill yet, so there is no by-reason view.
 */
@Service
public class DiscountReportService {

    public static final String VIEW = "reporting.discount.view";
    private static final int MIN_SEARCH = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final SalesDiscountHistory history;
    private final PermissionChecker permissions;

    DiscountReportService(SalesDiscountHistory history, PermissionChecker permissions) {
        this.history = history;
        this.permissions = permissions;
    }

    /** Money is an exact decimal string (4 dp); {@code discountPct} is discount over gross, 2 dp. Never floats. */
    @Schema(name = "DiscountItemRow")
    public record ItemRow(UUID itemId, String itemCode, String itemName, long lineCount, long invoiceCount,
            String gross, String discount, String discountPct) {
    }

    @Schema(name = "DiscountItemPage")
    public record ItemPage(List<ItemRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "DiscountUserRow")
    public record UserRow(UUID userId, String userName, long invoiceCount, String gross, String discount,
            String discountPct) {
    }

    @Schema(name = "DiscountUserPage")
    public record UserPage(List<UserRow> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public ItemPage items(UUID branchId, LocalDate from, LocalDate to, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        DiscountFilter filter = filter(branchId, from, to, q);
        long total = history.byItemCount(tenantId, filter);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<ItemRow> rows = offset >= total ? List.of()
                : history.byItem(tenantId, filter, (int) offset, size).stream()
                        .map(r -> new ItemRow(r.itemId(), r.itemCode(), r.itemName(), r.lineCount(),
                                r.invoiceCount(), money(r.gross()), money(r.discount()), pct(r.discount(), r.gross())))
                        .toList();
        return new ItemPage(rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public UserPage users(UUID branchId, LocalDate from, LocalDate to, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        DiscountFilter filter = filter(branchId, from, to, q);
        long total = history.byUserCount(tenantId, filter);
        long offset = (long) page * size;
        List<UserRow> rows = offset >= total ? List.of()
                : history.byUser(tenantId, filter, (int) offset, size).stream()
                        .map(r -> new UserRow(r.userId(), r.userName(), r.invoiceCount(), money(r.gross()),
                                money(r.discount()), pct(r.discount(), r.gross())))
                        .toList();
        return new UserPage(rows, page, size, total, pages(total, size));
    }

    static DiscountFilter filter(UUID branchId, LocalDate from, LocalDate to, String q) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID",
                    "The From date must be on or before the To date.");
        }
        return new DiscountFilter(branchId, from, to, search(q));
    }

    static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    /** Discount as a share of the value before discount; "0.00" when there is nothing to divide by. */
    static String pct(BigDecimal discount, BigDecimal gross) {
        if (gross.signum() <= 0) {
            return "0.00";
        }
        return discount.multiply(HUNDRED).divide(gross, 2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String search(String q) {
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
