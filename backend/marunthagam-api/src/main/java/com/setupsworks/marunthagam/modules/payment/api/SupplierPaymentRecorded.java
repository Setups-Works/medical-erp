package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A payment to a supplier was recorded. Published inside the recording transaction, so a listener that fails undoes it.
 * {@code modeCode} is the payment mode; the books look up which cash or bank ledger it settles to.
 */
public record SupplierPaymentRecorded(UUID tenantId, UUID branchId, UUID paymentId, String docNo, LocalDate paymentDate,
        UUID supplierId, BigDecimal amount, String modeCode) {
}
