package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BatchMovementPage")
public record BatchMovementPageResponse(List<BatchMovementResponse> items, int page, int size, long totalItems, int totalPages) {
}
