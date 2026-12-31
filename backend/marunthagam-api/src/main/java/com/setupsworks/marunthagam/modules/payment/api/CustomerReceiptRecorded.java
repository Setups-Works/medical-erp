package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A receipt was recorded, inside the recording transaction. */
public record CustomerReceiptRecorded(UUID tenantId, UUID branchId, UUID receiptId, String docNo, LocalDate receiptDate,
        UUID customerId, String customerName, BigDecimal amount, String modeCode) {
}
