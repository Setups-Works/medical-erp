package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FleetVehicle")
public record FleetVehicleResponse(UUID id, String name, String kind, String registrationNo, LocalDate insuranceUntil,
        LocalDate pollutionUntil, boolean active, long version) {
}
