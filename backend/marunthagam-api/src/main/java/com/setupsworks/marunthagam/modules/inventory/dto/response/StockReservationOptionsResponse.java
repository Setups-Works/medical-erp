package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockReservationOptions")
public record StockReservationOptionsResponse(List<StockReservationBranchResponse> branches, List<String> sourceTypes, int manualMaxDays, int textMaxLength, boolean canManage) {
}
