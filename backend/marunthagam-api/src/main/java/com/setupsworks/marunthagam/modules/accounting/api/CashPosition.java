package com.setupsworks.marunthagam.modules.accounting.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What the Cash-in-hand and Bank Accounts ledgers stand at (Dr positive), after posting any sale the books do not yet
 * hold. Writes, so call it in a read-write transaction. The caller checks permission.
 */
public interface CashPosition {

    record Balances(BigDecimal cash, BigDecimal bank) {
    }

    Balances balances(UUID tenantId, LocalDate asOn);
}
