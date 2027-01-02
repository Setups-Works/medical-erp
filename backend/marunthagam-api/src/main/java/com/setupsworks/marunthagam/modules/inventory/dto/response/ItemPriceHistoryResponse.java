package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ItemPriceHistory")
public record ItemPriceHistoryResponse(List<ItemPriceEntryResponse> items) {
}
