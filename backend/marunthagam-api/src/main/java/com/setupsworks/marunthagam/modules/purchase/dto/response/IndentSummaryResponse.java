package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentSummary")
public record IndentSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, LocalDate neededBy,
        String source, String status, long lines, long handledLines) {
}
