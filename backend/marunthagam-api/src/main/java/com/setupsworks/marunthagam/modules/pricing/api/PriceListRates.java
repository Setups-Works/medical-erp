package com.setupsworks.marunthagam.modules.pricing.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Selling rates before GST from one active price list (PRC-02). No permission check: the caller checks its own. */
public interface PriceListRates {

    Optional<String> name(UUID tenantId, UUID priceListId);

    Optional<BigDecimal> rate(UUID tenantId, UUID priceListId, UUID itemId);
}
