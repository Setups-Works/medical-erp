package com.setupsworks.marunthagam.modules.taxation.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** The tax invoice of a transfer between two GSTINs was posted, or cancelled ({@code cancelled}), in the publisher's transaction. */
public record TransferInvoicePosted(UUID tenantId, UUID invoiceId, UUID fromBranchId, UUID toBranchId, String docNo,
        LocalDate docDate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, boolean cancelled) {
}
