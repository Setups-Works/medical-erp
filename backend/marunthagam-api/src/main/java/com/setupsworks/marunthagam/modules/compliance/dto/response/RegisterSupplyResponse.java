package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RegisterSupply")
public record RegisterSupplyResponse(String drugName, String quantity, String manufacturer, String batchNo, LocalDate expiryDate) {
}
