package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockTransferSummary")
public record StockTransferSummaryResponse(UUID id, UUID fromBranchId, String fromBranchName, UUID toBranchId, String toBranchName,
        String docNo, LocalDate docDate, String status, long lines, UUID indentId, Instant dispatchedAt) {
}
