package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryPlan")
public record DeliveryPlanResponse(List<DeliveryTripResponse> trips, List<TripChallanResponse> waiting) {
}
