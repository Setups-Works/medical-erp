package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Read-only batch lookup for other modules (a purchase return names the batches the goods come from). */
public interface BatchLookup {

    /** The tenant's batches among these ids; unknown ids and another tenant's are left out. */
    List<BatchRef> find(UUID tenantId, Collection<UUID> batchIds);

    /** {@code onHandQty} is the batch's stock balance, 0 when it has none. */
    record BatchRef(UUID id, UUID branchId, UUID itemId, String batchNo, LocalDate expiryDate, BigDecimal onHandQty) {
    }
}
