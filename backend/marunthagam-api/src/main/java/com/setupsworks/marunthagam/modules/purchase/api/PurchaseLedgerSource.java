package com.setupsworks.marunthagam.modules.purchase.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Read-only feed of one supplier's POSTED purchase invoices for the supplier ledger (PTY-06, in reporting). Drafts and
 * reversed invoices are never returned: a draft is not a purchase yet and a reversed one did not happen. The caller
 * checks permission.
 */
public interface PurchaseLedgerSource {

    /** {@code amount} is the invoice's grand total (a snapshot on the document, never recomputed). */
    record LedgerInvoice(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, BigDecimal amount) {
    }

    /** An invoice of any status, for modules that point at one (a supplier payment allocates to it). */
    record InvoiceRef(UUID id, String docNo, LocalDate docDate, UUID supplierId, UUID branchId, String status,
            BigDecimal amount) {
    }

    /** The tenant's invoices among {@code ids}, any status; an id that is unknown or another tenant's is left out. */
    List<InvoiceRef> invoices(UUID tenantId, Collection<UUID> ids);

    /** Every posted invoice of the supplier, all branches and dates, oldest first (date, then id). */
    List<LedgerInvoice> postedInvoices(UUID tenantId, UUID supplierId);
}
