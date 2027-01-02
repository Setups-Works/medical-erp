package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;

/** Which invoices a purchase report looks at. Every part but the tenant is optional; "any" values stand in for null. */
public record PurchaseScope(UUID tenantId, UUID supplierId, UUID branchId, LocalDate from, LocalDate to, String status,
        String pattern) {

    private static final UUID NOBODY = new UUID(0, 0);

    /** {@code text} is matched in the document number, the supplier's number and the supplier's name. */
    public static PurchaseScope of(UUID tenantId, UUID supplierId, UUID branchId, LocalDate from, LocalDate to,
            String status, String text) {
        return new PurchaseScope(tenantId, supplierId == null ? NOBODY : supplierId, branchId == null ? NOBODY : branchId,
                from == null ? LocalDate.of(1, 1, 1) : from, to == null ? LocalDate.of(9999, 12, 31) : to,
                status == null ? "" : status, text == null ? "%" : SearchText.contains(text));
    }

    public static PurchaseScope posted(UUID tenantId, UUID supplierId, UUID branchId, LocalDate from, LocalDate to) {
        return of(tenantId, supplierId, branchId, from, to, null, null);
    }

    public boolean anySupplier() {
        return NOBODY.equals(supplierId);
    }

    public boolean anyBranch() {
        return NOBODY.equals(branchId);
    }

    public boolean anyStatus() {
        return status.isEmpty();
    }
}
