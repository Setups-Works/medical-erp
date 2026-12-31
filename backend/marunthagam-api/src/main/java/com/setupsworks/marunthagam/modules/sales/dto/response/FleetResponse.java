package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Fleet")
public record FleetResponse(List<DeliveryBranchResponse> branches, List<FleetVehicleKindResponse> vehicleKinds,
        List<FleetRiderResponse> riders, List<FleetVehicleResponse> vehicles, List<FleetShiftResponse> shifts, List<FleetZoneResponse> zones, LocalDate today,
        boolean canManage) {
}
