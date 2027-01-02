package com.setupsworks.marunthagam.modules.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;

@Schema(name = "StockReservationReleaseRequest")
public record StockReservationReleaseRequest(@Size(max = 200) String reason) {
}
