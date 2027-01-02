package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockReservationBranch")
public record StockReservationBranchResponse(UUID id, String name) {
}
