package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only figures of POSTED wholesale sales invoices (cancelled and draft ones left out, retail left out, all
 * branches, before returns) for the Wholesale dashboard (DSH-03, in reporting). No permission check: the caller does it.
 * Dates are inclusive, on the invoice date.
 */
public interface WholesaleSalesFigures {

    record Totals(long invoices, BigDecimal total) {
    }

    /** {@code partyId} is null for invoices typed with a name only. */
    record Customer(UUID partyId, String name, long invoices, BigDecimal total) {
    }

    /** {@code salesmanId} / {@code name} are null for sales to customers that have no salesman assigned. */
    record SalesmanSales(UUID salesmanId, String name, long invoices, BigDecimal total) {
    }

    Totals totals(UUID tenantId, LocalDate from, LocalDate to);

    /** Biggest buyers first. */
    List<Customer> topCustomers(UUID tenantId, LocalDate from, LocalDate to, int limit);

    /**
     * Sales per salesman, biggest first. A bill belongs to the salesman set up on its customer
     * ({@code customer_sales_setup.salesman_id}); the invoice does not store one yet. One row with a null salesman
     * holds the bills of customers without one.
     */
    List<SalesmanSales> bySalesman(UUID tenantId, LocalDate from, LocalDate to);
}
