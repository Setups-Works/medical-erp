package com.setupsworks.marunthagam.modules.catalog.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Unit conversions of the current tenant (CAT-17): "how many tablets in a box". Purchase, stock and billing ask this
 * instead of reading the conversion table.
 */
public interface UnitConversions {

    /**
     * How many of {@code smaller} one {@code larger} holds, following the chain (box to strip to tablet multiplies the
     * steps). Empty when {@code smaller} is not below {@code larger} in a chain. Same unit gives 1.
     */
    Optional<BigDecimal> factor(UUID larger, UUID smaller);
}
