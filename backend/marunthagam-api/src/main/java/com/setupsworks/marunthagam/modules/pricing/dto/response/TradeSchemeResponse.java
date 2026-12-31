package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeKind;

import io.swagger.v3.oas.annotations.media.Schema;

/** Amounts and percentages are exact decimal text, never JSON numbers. */
@Schema(name = "TradeScheme")
public record TradeSchemeResponse(UUID id, String name, TradeSchemeKind kind, UUID itemId, String itemName, UUID partyId,
        String partyName, String minSpend, String discountPct, UUID freeItemId, String freeItemName, String freeQty,
        LocalDate validFrom, LocalDate validTo, boolean active, SchemeState state, String notes, long version,
        Instant updatedAt) {
}
