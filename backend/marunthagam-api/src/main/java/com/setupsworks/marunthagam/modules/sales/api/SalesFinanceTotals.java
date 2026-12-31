package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read-only money totals of POSTED sales invoices for the Financial dashboard. No permission check: the caller does it. */
public interface SalesFinanceTotals {

    /** {@code paymentMode} is the label snapshotted on the invoices; null when none was recorded. */
    record ModeTotal(String paymentMode, long invoices, BigDecimal total) {
    }

    /** {@code tax} = CGST + SGST + IGST + cess of the same invoices. */
    record Totals(BigDecimal total, BigDecimal tax) {
    }

    /** Dates are inclusive, on the invoice date, all branches. */
    Totals totals(UUID tenantId, LocalDate from, LocalDate to);

    /** The same, for one branch; a null branch is every branch. */
    Totals totals(UUID tenantId, UUID branchId, LocalDate from, LocalDate to);

    List<ModeTotal> byPaymentMode(UUID tenantId, UUID branchId, LocalDate from, LocalDate to);

    DayFigures dayFigures(UUID tenantId, UUID branchId, LocalDate from, LocalDate to);

    /** Biggest total first. */
    List<ModeTotal> byPaymentMode(UUID tenantId, LocalDate from, LocalDate to);

    /** The same invoices' tax by head, for the set-off. */
    java.util.Map<com.setupsworks.marunthagam.common.money.GstSetOff.Head, BigDecimal> taxByHead(UUID tenantId, LocalDate from,
            LocalDate to);

    /**
     * What happened to the money of the same invoices: {@code paidAtBill} is what was handed over at the bill (the
     * amount tendered less the change given back, never more than the bill), {@code onCredit} the rest.
     * Invoices without any tender (wholesale, on account) are wholly on credit.
     */
    record DayFigures(long invoices, BigDecimal paidAtBill, BigDecimal onCredit) {
    }

    DayFigures dayFigures(UUID tenantId, LocalDate from, LocalDate to);
}
