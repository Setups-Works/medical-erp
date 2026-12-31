package com.setupsworks.marunthagam.modules.accounting.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** What the books say each sale left the customer owing: the rest of the invoice was paid when it was made. */
public interface SaleOwed {

    /** Keyed by invoice id; an invoice with no voucher (nothing to post) has no entry. Current tenant only. */
    Map<UUID, BigDecimal> owed(UUID tenantId, Collection<UUID> invoiceIds);
}
