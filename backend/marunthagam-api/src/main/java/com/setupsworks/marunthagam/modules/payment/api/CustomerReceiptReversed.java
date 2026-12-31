package com.setupsworks.marunthagam.modules.payment.api;

import java.time.LocalDate;
import java.util.UUID;

/** A receipt was reversed on {@code on}, inside the reversing transaction. */
public record CustomerReceiptReversed(UUID tenantId, UUID branchId, UUID receiptId, String docNo, LocalDate on) {
}
