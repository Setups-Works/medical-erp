package com.setupsworks.marunthagam.modules.accounting.api;

import java.math.BigDecimal;
import java.util.UUID;

/** What contra vouchers (PTY-25) have already set off for a business, so its balances can show it. Current tenant only. */
public interface ContraTotals {

    /** Posted, not reversed, contra vouchers of the customer record; zero when there are none. */
    BigDecimal posted(UUID tenantId, UUID customerId);
}
