package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What is still open on a customer's posted invoices, so a receipt can be allocated. Implemented where the customer
 * maths lives (reporting), so the Record receipt form and the outstanding page can never disagree.
 */
public interface CustomerOpenInvoices {

    record Open(UUID invoiceId, UUID branchId, String docNo, LocalDate docDate, LocalDate dueDate, BigDecimal open) {
    }

    /** Oldest due first. No permission check: the caller does it. */
    List<Open> openInvoices(UUID tenantId, UUID customerId);
}
