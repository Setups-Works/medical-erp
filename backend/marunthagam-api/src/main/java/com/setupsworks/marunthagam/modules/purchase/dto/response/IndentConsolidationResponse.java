package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentConsolidation")
public record IndentConsolidationResponse(UUID warehouseBranchId, List<IndentConsolidatedItemResponse> items) {
}
