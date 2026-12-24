package com.setupsworks.marunthagam.modules.returns.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only feed of one customer's POSTED sales credit notes for the customer ledger (PTY-06, in reporting). Drafts and
 * cancelled notes are never returned. A note settled by REFUND is paid out in cash, so it never changes what the
 * customer owes and is not returned either; one that adjusts the outstanding or is kept for future bills is. The
 * caller checks permission.
 */
public interface CreditNoteLedgerSource {

    /** {@code amount} is the note's grand total (a snapshot on the document). */
    record LedgerCreditNote(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, BigDecimal amount) {
    }

    /** Every posted, not-refunded credit note given to the customer, all branches and dates, oldest first (date, then id). */
    List<LedgerCreditNote> postedCreditNotes(UUID tenantId, UUID customerId);

    /** The same notes for many customers in one query (the credit limit list), keyed by customer id, oldest first. */
    Map<UUID, List<LedgerCreditNote>> postedCreditNotesOf(UUID tenantId, Collection<UUID> customerIds);
}
