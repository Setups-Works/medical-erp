package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Everything a person can change on a {@link CustomerGroup}, already checked; null = not set. */
public record GroupTerms(String name, BigDecimal discountPct, BigDecimal maxDiscountPct, BigDecimal creditLimit,
        Integer creditDays, boolean active, String groupType, UUID priceListId) {
}
