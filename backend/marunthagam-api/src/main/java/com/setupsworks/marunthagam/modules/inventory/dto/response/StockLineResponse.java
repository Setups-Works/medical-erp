package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Quantities and money are exact decimal strings with 4 dp ("10.0000"), never JSON numbers. */
@Schema(name = "StockLine")
public record StockLineResponse(UUID itemId, String itemCode, String itemName, String onHandQty, long batchCount,
        String stockValue, LocalDate earliestExpiry, boolean hasExpired, boolean hasNearExpiry,
        @Schema(description = "Rack it is kept on; several codes when branches differ") String racks) {
}
