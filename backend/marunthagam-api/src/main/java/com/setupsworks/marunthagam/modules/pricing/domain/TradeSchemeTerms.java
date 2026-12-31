package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** What a {@link TradeScheme} says, already checked. */
public record TradeSchemeTerms(String name, TradeSchemeKind kind, UUID itemId, UUID partyId, BigDecimal minSpend,
        BigDecimal discountPct, UUID freeItemId, BigDecimal freeQty, LocalDate validFrom, LocalDate validTo,
        boolean active, String notes) {
}
