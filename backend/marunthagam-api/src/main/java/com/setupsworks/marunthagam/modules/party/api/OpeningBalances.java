package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.util.UUID;

/** Sum of suppliers' and customers' opening balances by side. The caller checks permission. */
public interface OpeningBalances {

    /** {@code debit}: they owe the business; {@code credit}: the business owes them. Opening figures, not current dues. */
    record OpeningTotals(BigDecimal debit, BigDecimal credit) {
    }

    OpeningTotals openingTotals(UUID tenantId);
}
