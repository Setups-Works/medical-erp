package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only feed of one supplier's payments for the supplier ledger and outstanding pages (PTY-06, ACC-09, in
 * reporting). A REVERSED payment is never returned. A RECORDED post-dated cheque is returned unless
 * {@code meno.payment.count-pdc-before-clearance} is off. The caller checks permission.
 */
public interface SupplierPaymentLedgerSource {

    /**
     * {@code amount} is the whole payment; {@code allocations} maps purchase invoice id to the amount allocated to it
     * (their sum is at most {@code amount}; the rest is on account).
     */
    record LedgerPayment(UUID id, String docNo, LocalDate paymentDate, UUID branchId, String branchName,
            BigDecimal amount, Map<UUID, BigDecimal> allocations) {
    }

    /** Every counted payment to the supplier, all branches and dates, oldest first (date, then id). */
    List<LedgerPayment> countedPayments(UUID tenantId, UUID supplierId);
}
