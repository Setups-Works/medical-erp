package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockCountSummary")
public record StockCountSummaryResponse(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String scope, String status, long lines, long counted, long differences) {
}
