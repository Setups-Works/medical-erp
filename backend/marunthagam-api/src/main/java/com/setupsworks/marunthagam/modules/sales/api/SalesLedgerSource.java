package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only feed of one customer's POSTED sales invoices for the customer ledger (PTY-06, in reporting). Drafts and
 * cancelled invoices are never returned, and neither are walk-in bills (no customer on the bill). The caller checks
 * permission. A later receipts module adds its own feed beside this one; nothing here changes for it.
 */
public interface SalesLedgerSource {

    /** {@code amount} is the invoice's grand total (a snapshot on the document, never recomputed). */
    record LedgerInvoice(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, BigDecimal amount) {
    }

    /** Every posted invoice made out to the customer, all branches and dates, oldest first (date, then id). */
    List<LedgerInvoice> postedInvoices(UUID tenantId, UUID customerId);

    /**
     * The same documents for many customers in one query (the credit limit list): each customer's invoices oldest
     * first, keyed by customer id. A customer with no invoice has no entry.
     */
    Map<UUID, List<LedgerInvoice>> postedInvoicesOf(UUID tenantId, Collection<UUID> customerIds);
}
