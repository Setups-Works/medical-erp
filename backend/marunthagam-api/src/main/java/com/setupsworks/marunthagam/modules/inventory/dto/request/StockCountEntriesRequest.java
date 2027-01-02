package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockCountEntriesRequest")
public record StockCountEntriesRequest(List<StockCountEntryRequest> entries) {
}
