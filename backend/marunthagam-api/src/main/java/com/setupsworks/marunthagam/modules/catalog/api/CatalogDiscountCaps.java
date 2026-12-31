package com.setupsworks.marunthagam.modules.catalog.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Item and category maximum discounts for pricing policy evaluation. */
public interface CatalogDiscountCaps {

    record ItemCaps(BigDecimal maxDiscountPct) {
    }

    /** Empty when the item does not belong to the supplied tenant; the cap may be unset. */
    Optional<ItemCaps> forItem(UUID tenantId, UUID itemId);
}
