package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Dead and slow stock by the rules of the dead stock report (INV-13), for other modules' reports. No permission check. */
public interface IdleStock {

    /** {@code classification} DEAD or SLOW; {@code lastSale} null when it was never sold; {@code value} at landed cost. */
    record Idle(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, String classification, BigDecimal qty, BigDecimal value, LocalDate lastSale) {
    }

    /** Worst value first, at most {@code limit}. */
    List<Idle> idle(UUID tenantId, Collection<UUID> branchIds, int limit);

    /** What is on the shelf now, per branch and medicine, for the given branches: units and landed cost. */
    List<OnShelf> onShelf(UUID tenantId, Collection<UUID> branchIds);

    record OnShelf(UUID branchId, UUID itemId, BigDecimal qty, BigDecimal value) {
    }
}
