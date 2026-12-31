package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ControlledStock")
public record ControlledStockResponse(List<String> schedules, LocalDate from, LocalDate to, boolean truncated, List<ControlledStockRowResponse> items) {
}
