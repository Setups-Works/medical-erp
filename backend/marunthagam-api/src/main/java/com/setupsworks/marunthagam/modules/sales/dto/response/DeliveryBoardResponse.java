package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryBoard")
public record DeliveryBoardResponse(List<DeliveryBranchResponse> branches, List<DeliveryRiderResponse> riders, List<DeliveryOrderResponse> orders) {
}
