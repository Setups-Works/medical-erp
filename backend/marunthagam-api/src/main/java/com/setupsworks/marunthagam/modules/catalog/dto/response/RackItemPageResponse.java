package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The medicines kept on a rack, in the API_GUIDELINES.md page envelope. */
@Schema(name = "RackItemPage")
public record RackItemPageResponse(List<RackItem> items, int page, int size, long totalItems, int totalPages) {

    @Schema(name = "RackItem")
    public record RackItem(UUID itemId, String itemCode, String itemName, boolean active) {
    }
}
