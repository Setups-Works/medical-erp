package com.setupsworks.meno.modules.pricing.api;

import java.math.BigDecimal;
import java.util.UUID;

/** The highest discount the current person may give on a medicine to a customer (PRC-06). */
public interface DiscountLimit {

    BigDecimal maximumPct(UUID itemId, UUID partyId);
}
