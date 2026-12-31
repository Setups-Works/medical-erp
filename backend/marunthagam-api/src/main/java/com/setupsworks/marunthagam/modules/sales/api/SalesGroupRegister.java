package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Net sales and profit by product group for the group register (RPT-22): posted bills less posted sales returns, in a
 * period and in the period of the same length just before it. The caller checks permission.
 */
public interface SalesGroupRegister {

    enum Grouping {
        GROUP, CATEGORY, BRAND, MANUFACTURER
    }

    /**
     * {@code qty} and {@code amount} (before GST) are net of returns. {@code costedAmount} and {@code cost} cover sold
     * lines with a known batch cost, and are not reduced by returns. {@code previousAmount} is the net amount of the
     * earlier period.
     */
    record Row(String key, String name, BigDecimal qty, BigDecimal amount, BigDecimal costedAmount, BigDecimal cost,
            BigDecimal previousAmount) {
    }

    /** Biggest amount first. {@code from} and {@code to} are inclusive and required. */
    List<Row> rows(UUID tenantId, Grouping by, UUID branchId, LocalDate from, LocalDate to, int offset, int limit);

    long count(UUID tenantId, Grouping by, UUID branchId, LocalDate from, LocalDate to);
}
