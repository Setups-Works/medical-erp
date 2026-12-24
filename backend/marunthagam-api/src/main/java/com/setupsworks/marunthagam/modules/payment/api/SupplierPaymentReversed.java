package com.setupsworks.marunthagam.modules.payment.api;

import java.time.LocalDate;
import java.util.UUID;

/** A recorded supplier payment was reversed. Published inside the reversing transaction. */
public record SupplierPaymentReversed(UUID tenantId, UUID branchId, UUID paymentId, String docNo, LocalDate on) {
}
