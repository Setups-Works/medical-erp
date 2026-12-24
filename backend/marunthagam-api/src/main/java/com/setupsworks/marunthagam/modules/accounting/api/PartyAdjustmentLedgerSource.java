package com.setupsworks.marunthagam.modules.accounting.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only feed of the contra vouchers and interest notes of one party for the customer and supplier ledger and
 * outstanding pages (PTY-25, PTY-29, in reporting). A reversed document is never returned. No permission check: the
 * caller's module does that. Current tenant only.
 */
public interface PartyAdjustmentLedgerSource {

    /** {@code kind} is CONTRA or INTEREST_NOTE; {@code amount} is positive. */
    record Posted(UUID id, String kind, String docNo, LocalDate docDate, UUID branchId, String branchName, BigDecimal amount) {
    }

    /** Contra vouchers (they reduce what the customer owes) and interest notes (they add to it) made out to the customer, oldest first. */
    List<Posted> forCustomer(UUID tenantId, UUID customerId);

    /** The same for many customers in one query (the credit limit list), keyed by customer id, oldest first. */
    java.util.Map<UUID, List<Posted>> forCustomers(UUID tenantId, java.util.Collection<UUID> customerIds);

    /** Contra vouchers of the same business in its supplier role (they reduce what we owe), oldest first. */
    List<Posted> forSupplier(UUID tenantId, UUID supplierId);
}
