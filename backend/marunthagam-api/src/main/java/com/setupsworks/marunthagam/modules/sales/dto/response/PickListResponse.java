package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PickList")
public record PickListResponse(UUID orderId, String docNo, String customerName, UUID branchId, String branchName, List<PickLineResponse> lines, boolean complete) {
}
