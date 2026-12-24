package com.setupsworks.marunthagam.modules.returns.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Read-only feed of one customer's POSTED sales credit notes (what a return becomes on paper) for the customer
 * history page (CRM-01, in reporting). Unlike {@link CreditNoteLedgerSource} a note settled by refund IS included:
 * the page shows what was given back, not what the customer owes. Drafts and cancelled notes never appear. Every call
 * is limited to {@code branchIds} (an empty collection answers nothing). No permission check: the caller's module does that.
 */
public interface CustomerCreditNotes {

    /** {@code total} is the note's grand total; {@code settleMode} is the stored settlement code (e.g. REFUND), or null. */
    record Note(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, BigDecimal total,
            String settleMode) {
    }

    /** {@code filteredTotal} is the sum over every note matching the filter, not only this page. */
    record NotePage(List<Note> items, long totalItems, BigDecimal filteredTotal) {
    }

    record NoteTotals(long count, BigDecimal total) {
    }

    NoteTotals totals(UUID tenantId, UUID customerId, Collection<UUID> branchIds);

    /** Newest first (date, then id). {@code from} / {@code to} are inclusive and optional. */
    NotePage notes(UUID tenantId, UUID customerId, Collection<UUID> branchIds, LocalDate from, LocalDate to, int offset,
            int limit);
}
