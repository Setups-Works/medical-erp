package com.setupsworks.meno.modules.purchase.api;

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
}
