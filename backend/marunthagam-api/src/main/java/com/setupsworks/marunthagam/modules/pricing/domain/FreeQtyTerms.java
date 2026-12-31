package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** What a {@link FreeQtyScheme} says, already checked. */
public record FreeQtyTerms(UUID itemId, SchemeUse appliesTo, BigDecimal buyQty, BigDecimal freeQty, LocalDate validFrom,
        LocalDate validTo, boolean active, String notes) {
}
