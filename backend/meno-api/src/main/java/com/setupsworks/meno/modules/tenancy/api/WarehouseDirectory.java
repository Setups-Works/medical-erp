package com.setupsworks.meno.modules.tenancy.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read-only warehouse list for other modules (catalog's default in / out warehouse of a medicine, CAT-27). */
public interface WarehouseDirectory {

    /** The tenant's active warehouses, by branch then name. */
    List<WarehouseSummary> activeWarehouses(UUID tenantId);

    /** One warehouse of this tenant (active or not); empty for another tenant's id. */
    Optional<WarehouseSummary> find(UUID tenantId, UUID id);

    record WarehouseSummary(UUID id, UUID branchId, String branchName, String code, String name, boolean coldRoom,
            boolean active) {
    }
}
