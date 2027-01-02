package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Which open order lines a query looks at. A part that is left out is stored as "any", never as null. */
public record OpenLineFilter(UUID tenantId, UUID supplierId, UUID branchId, String pattern, Collection<UUID> orderIds) {

    private static final UUID ANY = new UUID(0, 0);

    public OpenLineFilter {
        supplierId = supplierId == null ? ANY : supplierId;
        branchId = branchId == null ? ANY : branchId;
        pattern = pattern == null ? "%" : pattern;
        orderIds = orderIds == null || orderIds.isEmpty() ? List.of(ANY) : List.copyOf(orderIds);
    }

    /** Every open line of the business. */
    public static OpenLineFilter all(UUID tenantId) {
        return new OpenLineFilter(tenantId, null, null, null, null);
    }

    public boolean anySupplier() {
        return ANY.equals(supplierId);
    }

    public boolean anyBranch() {
        return ANY.equals(branchId);
    }

    public boolean anyOrder() {
        return orderIds.contains(ANY);
    }
}
