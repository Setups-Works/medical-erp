package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What the books need of a posted sales invoice (ACC-04): the snapshot on the document, never recomputed. */
public interface SalesBookSource {

    record Paid(String tender, BigDecimal amount) {
    }

    /** {@code payments} is empty for a back-office invoice; a counter bill's add up to {@code grandTotal}. */
    record Sale(UUID invoiceId, UUID branchId, String docNo, LocalDate docDate, UUID partyId, String partyName,
            String paymentMode, BigDecimal grandTotal, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal cess, BigDecimal tcs, BigDecimal tds, List<Paid> payments, BigDecimal charges) {
    }

    Optional<Sale> find(UUID tenantId, UUID invoiceId);

    /** Every posted invoice, oldest first. */
    List<UUID> postedIds(UUID tenantId);
}
