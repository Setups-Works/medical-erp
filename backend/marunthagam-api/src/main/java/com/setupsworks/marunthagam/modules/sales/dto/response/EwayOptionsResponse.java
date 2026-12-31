package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EwayOptions")
public record EwayOptionsResponse(List<EwayOptionResponse> modes, List<EwayOptionResponse> vehicleTypes, String threshold, LocalDate today, int distanceMin, int distanceMax, int reasonMaxLength, int bulkMax, List<String> statuses) {
}
