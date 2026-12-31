package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read-only warehouse list for other modules (catalog's default in / out warehouse of a medicine, CAT-27). */
public interface WarehouseDirectory {

    /** The tenant's active warehouses, by branch then name. */
    List<WarehouseSummary> activeWarehouses(UUID tenantId);

    /** One warehouse of this tenant (active or not); empty for another tenant's id. */
    Optional<WarehouseSummary> find(UUID tenantId, UUID id);

    /** A branch's default receiving and issuing warehouse; both null when none is set. Never another tenant's. */
    BranchDefaults branchDefaults(UUID tenantId, UUID branchId);

    record BranchDefaults(UUID defaultInWarehouseId, UUID defaultOutWarehouseId) {
    }

    record WarehouseSummary(UUID id, UUID branchId, String branchName, String code, String name, boolean coldRoom,
            boolean active) {
    }
}
