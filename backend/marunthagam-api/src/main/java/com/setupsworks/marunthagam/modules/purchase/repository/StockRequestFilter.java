package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Collection;
import java.util.UUID;

/** Which stock requests a query looks at. A part that is left out is stored as "any", never as null. */
public record StockRequestFilter(UUID tenantId, Collection<UUID> branches, String status, UUID branchId, String pattern) {

    private static final UUID ANY = new UUID(0, 0);

    public StockRequestFilter {
        status = status == null ? "" : status;
        branchId = branchId == null ? ANY : branchId;
        pattern = pattern == null ? "%" : pattern;
    }

    public boolean anyStatus() {
        return status.isEmpty();
    }

    public boolean anyBranch() {
        return ANY.equals(branchId);
    }
}
