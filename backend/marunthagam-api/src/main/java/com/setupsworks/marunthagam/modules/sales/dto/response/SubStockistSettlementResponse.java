package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockistSettlement")
public record SubStockistSettlementResponse(UUID id, LocalDate from, LocalDate to, String secondaryValue, String commissionPercent,
        String commissionAmount, int claimsCount, String claimsCredited, String creditNoteNo, LocalDate creditNoteDate,
        String notes, String status, String cancelReason, long version) {
}
