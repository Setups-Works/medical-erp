package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only sales registers for the sales report (RPT-02, ANX-06). Only POSTED invoices count. No permission check;
 * the caller's module does that.
 */
public interface SalesRegister {

    /** Every filter is optional. {@code q} (trimmed, 2+ letters) matches the bill number or the customer name. */
    record Filter(UUID branchId, LocalDate from, LocalDate to, String q) {
    }

    /** What the register can be summed by. */
    enum Grouping {
        DAY, MONTH, CUSTOMER, DOCTOR, USER, BRANCH
    }

    /** One group. {@code key} is stable (date, month or id; empty for "none recorded"). */
    record GroupRow(String key, String label, long invoices, BigDecimal taxable, BigDecimal tax, BigDecimal total) {
    }

    record BillRow(UUID invoiceId, String docNo, LocalDate docDate, String branchName, String customerName,
            String doctorName, String userName, String paymentMode, BigDecimal taxable, BigDecimal tax,
            BigDecimal total) {
    }

    /** One counter shift. An open shift shows the bills posted since it opened. {@code closedAt} null while open. */
    record ShiftRow(UUID shiftId, String branchName, String cashierName, Instant openedAt, Instant closedAt,
            long bills, BigDecimal total) {
    }

    /** DAY and MONTH newest first; the others biggest total first, then label. */
    List<GroupRow> groups(UUID tenantId, Grouping by, Filter filter, int offset, int limit);

    long groupCount(UUID tenantId, Grouping by, Filter filter);

    /** Newest first. */
    List<BillRow> bills(UUID tenantId, Filter filter, int offset, int limit);

    long billCount(UUID tenantId, Filter filter);

    /** Newest first; dates are the shift's opening day in India; {@code q} is ignored. */
    List<ShiftRow> shifts(UUID tenantId, Filter filter, int offset, int limit);

    long shiftCount(UUID tenantId, Filter filter);
}
