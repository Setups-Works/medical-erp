package com.setupsworks.marunthagam.modules.sales.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only view of the tenant's salesman master (Document masters, {@code salesman}) for modules that give work to a
 * salesman or collector (collection sheets, WHS-21). No permission check here; the caller's module does that.
 */
public interface SalesmanLookup {

    record SalesmanRef(UUID id, String code, String name, boolean active) {
    }

    /** The tenant's ACTIVE salesmen, by name. */
    List<SalesmanRef> activeSalesmen(UUID tenantId);

    /** Every salesman of the tenant, active or not, by name: the names on old sheets and reports. */
    List<SalesmanRef> salesmen(UUID tenantId);

    /** Any salesman of the tenant (active or not); empty when unknown or another tenant's. */
    Optional<SalesmanRef> find(UUID tenantId, UUID id);
}
