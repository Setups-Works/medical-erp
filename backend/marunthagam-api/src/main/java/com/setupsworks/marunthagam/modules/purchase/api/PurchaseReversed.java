package com.setupsworks.marunthagam.modules.purchase.api;

import java.time.LocalDate;
import java.util.UUID;

/** A posted purchase invoice was reversed (stock taken out again). Published inside the reversing transaction. */
public record PurchaseReversed(UUID tenantId, UUID branchId, UUID invoiceId, String docNo, LocalDate on) {
}
