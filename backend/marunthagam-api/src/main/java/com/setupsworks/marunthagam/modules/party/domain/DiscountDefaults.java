package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;

/** The discounts documents copy from a {@link Party}, in percent; null = not set. */
public record DiscountDefaults(BigDecimal discountPct, BigDecimal cashDiscountPct, BigDecimal specialDiscountPct,
        BigDecimal maxDiscountPct) {
}
