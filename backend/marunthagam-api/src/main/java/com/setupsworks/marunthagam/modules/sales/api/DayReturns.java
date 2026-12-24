package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

/**
 * The sales returns posted on one day, for the Retail dashboard (DSH-02). Declared here and implemented by returns,
 * which already depends on sales (the other direction would be a cycle). No permission check: the caller does it.
 */
public interface DayReturns {

    record Posted(long count, BigDecimal total) {
    }

    Posted posted(UUID tenantId, Collection<UUID> branchIds, LocalDate day);
}
