package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** totalItems and totalQty cover the whole filtered list, not just this page. */
@Schema(name = "RecallPage")
public record BatchRecallPageResponse(List<BatchRecallLineResponse> items, int page, int size, long totalItems, int totalPages,
        String totalQty) {
}
