package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TripChallan")
public record TripChallanResponse(UUID id, String docNo, String customerName) {
}
