package com.setupsworks.marunthagam.modules.returns.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The sales-return register for the sales report (ANX-06): POSTED sales credit notes only. The caller checks
 * permission.
 */
public interface CreditNoteRegister {

    /** Every filter is optional. {@code q} (trimmed, 2+ letters) matches the note number or the customer name. */
    record Filter(UUID branchId, LocalDate from, LocalDate to, String q) {
    }

    record Row(UUID id, String noteNo, LocalDate noteDate, String branchName, String customerName, BigDecimal taxable,
            BigDecimal tax, BigDecimal total) {
    }

    /** Newest first. */
    List<Row> notes(UUID tenantId, Filter filter, int offset, int limit);

    long count(UUID tenantId, Filter filter);
}
