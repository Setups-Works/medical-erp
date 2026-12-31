package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What each salesman or agent earns on a period's sales (PTY-28): posted bills less posted sales returns of the customers
 * on whose sales setup they are now, times that customer's own commission %, else the master's. The base is the value
 * before GST unless configured otherwise. One calculation for the reports and the voucher. Read-only; the caller checks
 * permission.
 */
public interface CommissionFigures {

    enum Payee {
        SALESMAN, AGENT
    }

    /** One customer of a payee. {@code percent} is the one applied; null when neither the customer nor the master has one. */
    record Customer(UUID partyId, String name, long bills, BigDecimal sales, BigDecimal returned, BigDecimal netSales,
            BigDecimal percent, BigDecimal commission) {
    }

    /** Every payee of the master, also those with no sales. Money is rounded to 2 decimals. */
    record Line(UUID payeeId, String code, String name, boolean active, BigDecimal masterPercent, long bills,
            BigDecimal sales, BigDecimal returned, BigDecimal netSales, BigDecimal commission, List<Customer> customers) {
    }

    /** {@code TAXABLE} or {@code TOTAL}: the value the percent is applied to. */
    String basis();

    /** {@code branchId} and {@code payeeId} may be null for all. */
    List<Line> lines(UUID tenantId, Payee payee, UUID payeeId, UUID branchId, LocalDate from, LocalDate to);
}
