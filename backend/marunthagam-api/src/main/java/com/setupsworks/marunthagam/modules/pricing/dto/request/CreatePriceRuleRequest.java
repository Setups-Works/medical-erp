package com.setupsworks.marunthagam.modules.pricing.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;

/** {@code scopeId}: the medicine or the manufacturer; left out for all medicines. */
@Schema(name = "PriceRuleCreateRequest")
public record CreatePriceRuleRequest(UUID priceListId, @Size(max = 14) String scopeType, UUID scopeId,
        @Size(max = 14) String kind, @Size(max = 12) String pct) {
}
