package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.SchemeState;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeUse;

import io.swagger.v3.oas.annotations.media.Schema;

/** Quantities are exact decimal text with 3 decimals ("10.000"), never JSON numbers. */
@Schema(name = "FreeQtyScheme")
public record FreeQtySchemeResponse(UUID id, UUID itemId, String itemCode, String itemName, SchemeUse appliesTo,
        String buyQty, String freeQty, LocalDate validFrom, LocalDate validTo, boolean active, SchemeState state,
        String notes, long version, Instant updatedAt) {
}
