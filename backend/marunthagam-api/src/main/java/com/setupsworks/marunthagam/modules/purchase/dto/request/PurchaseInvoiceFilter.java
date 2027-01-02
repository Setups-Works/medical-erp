package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.UUID;

/** What the invoice list may be narrowed to; every part is optional. */
public record PurchaseInvoiceFilter(String status, UUID supplierId, UUID branchId, String q, LocalDate from,
        LocalDate to) {
}
