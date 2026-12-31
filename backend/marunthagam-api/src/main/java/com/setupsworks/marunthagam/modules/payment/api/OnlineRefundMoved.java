package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Razorpay took a refund that pays out a credit note ({@code failed} false), or that refund failed later ({@code failed} true),
 * inside the transaction that records it. The note already credited cash; the money really left the online account.
 */
public record OnlineRefundMoved(UUID tenantId, UUID branchId, UUID refundId, boolean failed, BigDecimal amount, LocalDate on,
        String creditNoteNo) {
}
