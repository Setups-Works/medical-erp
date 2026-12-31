package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryTripRequest")
public record DeliveryTripRequest(UUID id, LocalDate date, UUID routeId, String vehicleNo, String driver, List<UUID> challanIds) {
}
