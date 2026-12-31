package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code description}: the rule in words. */
@Schema(name = "PriceRule")
public record PriceRuleResponse(UUID id, UUID priceListId, String priceListName, String scopeType, UUID scopeId,
        String scopeName, String kind, String description, String pct, boolean active, long version) {
}
