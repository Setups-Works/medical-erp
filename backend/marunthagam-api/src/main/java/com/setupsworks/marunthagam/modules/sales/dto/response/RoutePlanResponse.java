package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RoutePlan")
public record RoutePlanResponse(UUID id, String name, List<Integer> days, List<RouteRetailerResponse> retailers) {
}
