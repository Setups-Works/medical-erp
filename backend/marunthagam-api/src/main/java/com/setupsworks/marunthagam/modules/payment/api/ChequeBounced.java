package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A customer's cheque bounced on {@code on} with a bank charge to bill ({@code charge} > 0), inside the recording transaction. */
public record ChequeBounced(UUID tenantId, UUID branchId, UUID bounceId, String receiptDocNo, UUID customerId,
        String customerName, LocalDate on, BigDecimal charge) {
}
