package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What the books need of a posted sales invoice (ACC-04): the snapshot on the document, never recomputed. */
public interface SalesBookSource {

    /** {@code reference} is what was noted with it (a UPI or card number), or null. */
    record Paid(String tender, BigDecimal amount, String reference) {
    }

    /** {@code payments} is empty for a back-office invoice; a counter bill's add up to {@code grandTotal}. */
    record Sale(UUID invoiceId, UUID branchId, String docNo, LocalDate docDate, UUID partyId, String partyName,
            String paymentMode, BigDecimal grandTotal, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal cess, BigDecimal tcs, BigDecimal tds, List<Paid> payments, BigDecimal charges) {
    }

    Optional<Sale> find(UUID tenantId, UUID invoiceId);

    /** The posted invoice with a UPI payment carrying this reference: the oldest, when several do. */
    Optional<UUID> postedWithUpiReference(UUID tenantId, String reference);

    /** Every posted invoice, oldest first. */
    List<UUID> postedIds(UUID tenantId);
}
