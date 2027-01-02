package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.LocalDate;
import java.util.UUID;

/** Which posted purchase rates a price query looks at. A part that is left out is stored as "any", never as null. */
public record PriceScope(UUID tenantId, UUID itemId, UUID supplierId, UUID branchId, LocalDate from, LocalDate to,
        String pattern) {

    private static final UUID ANY = new UUID(0, 0);
    private static final LocalDate FIRST_DAY = LocalDate.of(1900, 1, 1);
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);

    public PriceScope {
        itemId = itemId == null ? ANY : itemId;
        supplierId = supplierId == null ? ANY : supplierId;
        branchId = branchId == null ? ANY : branchId;
        from = from == null ? FIRST_DAY : from;
        to = to == null ? LAST_DAY : to;
    }

    public boolean anyItem() {
        return ANY.equals(itemId);
    }

    public boolean anySupplier() {
        return ANY.equals(supplierId);
    }

    public boolean anyBranch() {
        return ANY.equals(branchId);
    }
}
