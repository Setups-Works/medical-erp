package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** What the latest stock of a medicine says about its MRP and cost, for margin price rules (PRC-03). No permission check: the caller checks its own. */
public interface ItemRateFacts {

    /** {@code mrp} and {@code landedCost} may each be null when the latest batch has none. */
    record Facts(BigDecimal mrp, BigDecimal landedCost) {
    }

    /** From the most recently received batch of the medicine that is not recalled; empty when it has no batch. */
    Optional<Facts> latest(UUID tenantId, UUID itemId);
}
