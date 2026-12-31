package com.setupsworks.marunthagam.modules.returns.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * POSTED sales credit notes of one bill that pay the customer back (settled by REFUND): what an online refund may pay out.
 * No permission check: the caller's module does that.
 */
public interface RefundNotes {

    record Note(UUID id, UUID branchId, String docNo, LocalDate date, BigDecimal total) {
    }

    /** Oldest first. */
    List<Note> ofInvoice(UUID tenantId, UUID invoiceId);
}
