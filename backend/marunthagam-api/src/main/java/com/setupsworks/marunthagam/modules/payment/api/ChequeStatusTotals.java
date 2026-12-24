package com.setupsworks.marunthagam.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Where the business's cheques stand, for the bank dashboard (ACX-08). All branches. The caller checks permission. */
public interface ChequeStatusTotals {

    /**
     * Issued: leaves given out and not yet paid by the bank. Received: customers' cheques recorded and not yet cleared; {@code postDated} of them carry a date after
     * {@code today}, so they can't be deposited yet.
     */
    record Totals(long issued, BigDecimal issuedAmount, long issuedCleared, long issuedCancelled, long received, BigDecimal receivedAmount, long postDated, BigDecimal postDatedAmount, long receivedCleared) {
    }

    Totals totals(UUID tenantId, LocalDate today);
}
