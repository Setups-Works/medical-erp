package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Read-only stock figures per branch and cost of goods sold, for the branch comparison. No permission check. */
public interface BranchStock {

    /** Values are quantity on hand times batch cost, 4 dp. A batch is near expiry inside the configured window. */
    record Figures(BigDecimal stockValue, long expiredBatches, BigDecimal expiredValue, long nearExpiryBatches,
            BigDecimal nearExpiryValue) {
    }

    /**
     * What one bill's stock cost. {@code costedLines} counts the bill lines whose every batch has a cost, so a caller can
     * tell a bill whose cost is only partly known.
     */
    record SaleCost(BigDecimal cost, int costedLines) {
    }

    /** The configured near-expiry window, in days. */
    int nearExpiryDays();

    /** Branches without stock are absent. */
    Map<UUID, Figures> byBranch(UUID tenantId);

    /** Bills without stock movements are absent. */
    Map<UUID, SaleCost> saleCosts(UUID tenantId, Collection<UUID> invoiceIds);
}
