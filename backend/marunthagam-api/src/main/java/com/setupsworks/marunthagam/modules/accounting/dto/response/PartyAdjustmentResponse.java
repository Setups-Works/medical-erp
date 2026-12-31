package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PartyAdjustment")
public record PartyAdjustmentResponse(UUID id, String kind, String docNo, LocalDate docDate, UUID branchId,
        String branchName, UUID customerId, String customerName, UUID supplierId, String supplierName, String amount,
        String status, String narration, LocalDate interestAsOf, String interestPct, String interestBasis,
        List<Line> lines, Instant reversedAt, String reversalReason, List<String> notes) {

    @Schema(name = "PartyAdjustmentLine")
    public record Line(String docNo, LocalDate dueDate, String openAmount, long daysOverdue, String interest) {
    }
}
