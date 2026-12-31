package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FleetVehicleKind")
public record FleetVehicleKindResponse(String code, String label) {
}
