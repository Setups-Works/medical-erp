package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "PendingOrderLinePage")
public record PendingOrderLinePageResponse(List<PendingOrderLineResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
