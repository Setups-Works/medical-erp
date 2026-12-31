package com.setupsworks.marunthagam.modules.pricing.api;

import java.math.BigDecimal;
import java.util.UUID;

/** The highest discount the current person may give on a medicine to a customer (PRC-06). */
public interface DiscountLimit {

    BigDecimal maximumPct(UUID itemId, UUID partyId);

    /** {@link #maximumPct} without a customer, for many medicines (DSK-02: the counter's offline copy). */
    java.util.Map<UUID, BigDecimal> maximumPct(java.util.Collection<UUID> itemIds);
}
