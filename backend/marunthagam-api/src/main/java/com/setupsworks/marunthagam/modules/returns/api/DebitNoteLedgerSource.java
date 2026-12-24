package com.setupsworks.marunthagam.modules.returns.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only feed of one supplier's POSTED purchase debit notes for the supplier ledger (PTY-06, in reporting). Drafts
 * and cancelled notes are never returned. The caller checks permission.
 */
public interface DebitNoteLedgerSource {

    /** {@code amount} is the note's grand total (a snapshot on the document). */
    record LedgerDebitNote(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, BigDecimal amount) {
    }

    /** Every posted debit note raised on the supplier, all branches and dates, oldest first (date, then id). */
    List<LedgerDebitNote> postedDebitNotes(UUID tenantId, UUID supplierId);
}
