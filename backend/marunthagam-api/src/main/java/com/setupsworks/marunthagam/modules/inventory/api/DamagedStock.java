package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Goods that can't be sold but are still in the shop (MKT-04), kept in a ledger of their own beside saleable stock. Every write runs in the
 * caller's transaction; the caller checks permission and audits its document. Taking out more than there is: 409 INVENTORY_DAMAGED_NOT_ENOUGH.
 */
public interface DamagedStock {

    record Line(UUID lineId, UUID batchId, BigDecimal qty) {
    }

    /** Damaged quantity per batch; a batch with none is left out. */
    Map<UUID, BigDecimal> onHand(UUID tenantId, Collection<UUID> batchIds);

    /** Customer returns that can't be sold again. */
    void fromCustomer(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId);

    void toSupplier(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId);

    void destroyed(UUID tenantId, UUID branchId, UUID destructionId, List<Line> lines, UUID userId);

    void destructionCancelled(UUID tenantId, UUID branchId, UUID destructionId, List<Line> lines, UUID userId);
}
