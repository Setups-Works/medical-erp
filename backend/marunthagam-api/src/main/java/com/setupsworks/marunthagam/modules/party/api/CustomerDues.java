package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** What a customer owes right now, from the books (implemented by {@code reporting}). No permission check. */
public interface CustomerDues {

    /**
     * {@code overdue} only counts where the customer has credit days; {@code oldestBillDays} is null when nothing is
     * open; {@code averagePaymentDays} is the amount-weighted days from bill to later receipt, null when none yet.
     */
    record Dues(BigDecimal outstanding, BigDecimal overdue, int openBills, Long oldestBillDays,
            Integer averagePaymentDays) {
    }

    Dues of(UUID tenantId, UUID customerId);

    /** Of every active customer at once; the same figures. */
    Map<UUID, Dues> ofAll(UUID tenantId);
}
