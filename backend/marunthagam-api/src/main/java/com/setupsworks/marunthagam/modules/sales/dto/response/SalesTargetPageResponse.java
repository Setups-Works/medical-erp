package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesTargetPage")
public record SalesTargetPageResponse(LocalDate from, LocalDate to, List<SalesTargetResponse> items, int page, int size, long totalItems, int totalPages) {
}
