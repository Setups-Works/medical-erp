package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the resolved period, the allowed types and the summary. */
@Schema(name = "MovementPage")
public record MovementPageResponse(LocalDate from, LocalDate to, List<String> types, List<MovementEntryResponse> items, int page,
        int size, long totalItems, int totalPages, MovementSummaryResponse summary) {
}
