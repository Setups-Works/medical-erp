package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What sold and what was returned per manufacturer in a period, for the manufacturer-wise report (RPT-20, in reporting). Posted bills and posted sales returns only; amounts are before GST; quantities
 * include free quantity. The row whose {@code key} is empty is medicines with no manufacturer. Read-only; the caller checks permission.
 */
public interface ManufacturerSales {

    record Row(String key, String name, long bills, BigDecimal soldQty, BigDecimal soldAmount, BigDecimal returnedQty, BigDecimal returnedAmount) {
    }

    /** Every manufacturer with a sale or a return in the period ({@code from} and {@code to} inclusive), optionally of one branch. */
    List<Row> rows(UUID tenantId, UUID branchId, LocalDate from, LocalDate to);
}
