package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockVoucherSummary")
public record StockVoucherSummaryResponse(UUID id, String docNo, LocalDate docDate, String direction, String reasonCode, String reasonLabel, UUID branchId,
        String branchName, String partyName, String status, long lines) {
}
