package com.setupsworks.marunthagam.modules.purchase.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** What given medicines were bought at, from POSTED purchase invoices (ANX-01). The caller checks permission. */
public interface PurchaseRates {

    /**
     * {@code qty} bought, its value before GST, and the line rate on the first and last invoice of the period. Free
     * quantity is not part of {@code qty}.
     */
    record Bought(BigDecimal qty, BigDecimal taxable, BigDecimal firstRate, BigDecimal lastRate) {
    }

    /** Medicines not bought in the period are absent. Dates are inclusive on the document date and may be null. */
    Map<UUID, Bought> bought(UUID tenantId, UUID branchId, LocalDate from, LocalDate to, Collection<UUID> itemIds);
}
