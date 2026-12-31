package com.setupsworks.marunthagam.modules.pricing.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;

/** The price list and the scope can't change. */
@Schema(name = "PriceRuleUpdateRequest")
public record UpdatePriceRuleRequest(@Size(max = 14) String kind, @Size(max = 12) String pct, boolean active) {
}
