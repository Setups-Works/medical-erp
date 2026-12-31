package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryTrip")
public record DeliveryTripResponse(UUID id, LocalDate date, String routeName, String vehicleNo, String driver, String status, List<TripChallanResponse> challans, List<TripPickLineResponse> pickList) {
}
