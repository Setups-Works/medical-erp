package com.setupsworks.marunthagam.modules.purchase.api;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What the business owes its suppliers, for the Purchase dashboard. Reporting works out supplier balances and depends on
 * purchase, so it implements this (no module cycle). The caller checks permission.
 */
public interface SupplierPayables {

    /** The sum of the balances on the Supplier outstanding pages; advances are not netted off. */
    BigDecimal owed(UUID tenantId);
}
