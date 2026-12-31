package com.setupsworks.marunthagam.modules.purchase.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Read-only money totals of POSTED purchase invoices for the Financial dashboard. The caller checks permission. */
public interface PurchaseFinanceTotals {

    /** {@code tax} = CGST + SGST + IGST + cess of the same invoices. */
    record Totals(BigDecimal total, BigDecimal tax) {
    }

    /** Dates are inclusive, on the document date, all branches. */
    Totals totals(UUID tenantId, LocalDate from, LocalDate to);

    /** The same, for one branch; a null branch is every branch. */
    Totals totals(UUID tenantId, UUID branchId, LocalDate from, LocalDate to);

    /** The same invoices' tax by head, for the set-off. */
    java.util.Map<com.setupsworks.marunthagam.common.money.GstSetOff.Head, BigDecimal> taxByHead(UUID tenantId, LocalDate from,
            LocalDate to);
}
