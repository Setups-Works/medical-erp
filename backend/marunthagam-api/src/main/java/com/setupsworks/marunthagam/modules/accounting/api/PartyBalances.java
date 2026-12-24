package com.setupsworks.marunthagam.modules.accounting.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What a customer owes and what is owed to the same business as a supplier, and the interest on a customer's overdue
 * invoices, worked out where the invoices live (the reporting module) and read here by the party documents (PTY-25,
 * PTY-29). Current tenant only; the implementation checks the outstanding permission.
 */
public interface PartyBalances {

    /** {@code receivable}: they owe us (0 or more). {@code payable}: we owe them as a supplier (0 or more). */
    record ContraLimits(UUID customerId, String customerName, UUID supplierId, String supplierName, BigDecimal receivable,
            BigDecimal payable) {
    }

    record InterestLine(UUID docId, String docNo, LocalDate dueDate, BigDecimal openAmount, long daysOverdue,
            BigDecimal interest) {
    }

    record InterestFigures(UUID customerId, String customerName, BigDecimal ratePct, String basis, List<InterestLine> lines,
            BigDecimal totalInterest) {
    }

    /** The linked supplier of this customer (or of this supplier, either id works) and both balances on {@code asOf}; empty when not linked. */
    Optional<ContraLimits> contraLimits(UUID tenantId, UUID partyId, LocalDate asOf);

    /** The customer's interest on overdue invoices on {@code asOf}; throws the report's own errors when off or not set. */
    InterestFigures interest(UUID tenantId, UUID customerId, LocalDate asOf);
}
