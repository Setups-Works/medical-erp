package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesCreditNoteSummary")
public record SalesCreditNoteSummaryResponse(UUID id, String creditNoteNo, LocalDate noteDate, UUID branchId, String branchName,
        String customerName, UUID partyId, UUID salesReturnId, String salesReturnNo, UUID salesInvoiceId,
        String salesInvoiceNo, String status, String settleMode, String settleLabel, String net,
        Instant postedAt) {
}
