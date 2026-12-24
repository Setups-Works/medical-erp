package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * How many units of each medicine a branch sold, for reorder figures. Declared here and implemented by {@code sales}
 * (which already depends on inventory), so that readers of it need no dependency on sales.
 */
public interface UnitsSold {

    /** Sold and free units on posted invoices dated {@code from}..{@code to} (inclusive). No permission check. */
    Map<UUID, BigDecimal> unitsSold(UUID tenantId, UUID branchId, LocalDate from, LocalDate to);
}
