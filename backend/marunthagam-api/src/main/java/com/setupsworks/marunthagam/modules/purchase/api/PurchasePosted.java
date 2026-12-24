package com.setupsworks.marunthagam.modules.purchase.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A purchase invoice went into stock. Published inside the posting transaction, so a listener that fails undoes the
 * posting. {@code charges} is freight plus other charges; the amounts are the document's own snapshot, and
 * {@code grandTotal = taxable + cgst + sgst + igst + charges + roundOff}. Without {@code inputCredit} the tax is cost.
 */
public record PurchasePosted(UUID tenantId, UUID branchId, UUID invoiceId, String docNo, LocalDate docDate,
        UUID supplierId, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal charges,
        BigDecimal roundOff, BigDecimal grandTotal, boolean inputCredit) {
}
