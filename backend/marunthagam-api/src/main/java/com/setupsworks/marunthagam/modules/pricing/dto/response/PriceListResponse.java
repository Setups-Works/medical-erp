package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code items}: how many medicines have a rate on it. */
@Schema(name = "PriceList")
public record PriceListResponse(UUID id, String name, boolean active, long items, long version) {
}
