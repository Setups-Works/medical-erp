package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only feed of customers' receipts for the customer ledger and outstanding pages (PTY-06, ACC-09, in reporting).
 * A REVERSED receipt is never returned. A RECORDED post-dated cheque is returned unless
 * {@code meno.payment.count-pdc-before-clearance} is off. The caller checks permission.
 */
public interface CustomerReceiptLedgerSource {

    /** {@code allocations} maps sales invoice id to the amount allocated to it; the rest is on account. */
    record LedgerReceipt(UUID id, UUID customerId, String docNo, LocalDate receiptDate, UUID branchId, String branchName,
            BigDecimal amount, Map<UUID, BigDecimal> allocations) {
    }

    /** Every counted receipt of these customers, all branches and dates, oldest first (date, then id). */
    List<LedgerReceipt> countedReceipts(UUID tenantId, Collection<UUID> customerIds);
}
