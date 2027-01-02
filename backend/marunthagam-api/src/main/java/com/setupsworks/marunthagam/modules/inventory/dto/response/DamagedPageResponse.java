package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** totalItems and totals cover the whole filtered list, not just this page. */
@Schema(name = "DamagedPage")
public record DamagedPageResponse(List<DamagedLineResponse> items, int page, int size, long totalItems, int totalPages,
        DamagedTotalsResponse totals, @Schema(description = "These goods can be returned to the supplier, put back or thrown away") boolean movable) {
}
