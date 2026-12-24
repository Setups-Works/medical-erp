package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only profit figures of POSTED sales invoices for the profit report (RPT-06, ANX-01). A line's cost is
 * (quantity + free quantity) at its batch's landed cost, else purchase rate; a line with neither is "uncosted" and is
 * left out of cost, costed sales and margin, never treated as pure profit. The caller checks permission.
 */
public interface SalesProfit {

    record Filter(UUID branchId, LocalDate from, LocalDate to) {
    }

    enum Grouping {
        BILL, ITEM, CATEGORY
    }

    /**
     * {@code taxable} is all sales before GST of the group; {@code costedTaxable} and {@code cost} cover only the lines
     * with a known cost. {@code qty} includes free quantity.
     */
    record Row(String key, String label, LocalDate date, BigDecimal qty, BigDecimal taxable, BigDecimal costedTaxable,
            BigDecimal cost, long uncostedLines) {
    }

    /** Bills newest first; medicines and categories biggest sales first. */
    List<Row> rows(UUID tenantId, Grouping by, Filter filter, int offset, int limit);

    long count(UUID tenantId, Grouping by, Filter filter);
}
