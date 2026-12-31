package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code onShift} null: the rider has no shift. */
@Schema(name = "FleetRider")
public record FleetRiderResponse(UUID id, String name, String phone, UUID vehicleId, UUID shiftId, LocalDate licenceUntil,
        Boolean onShift, boolean active, long version) {
}
