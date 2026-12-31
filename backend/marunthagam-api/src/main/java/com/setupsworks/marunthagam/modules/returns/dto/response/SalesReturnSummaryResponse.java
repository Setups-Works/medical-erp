package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnSummary")
public record SalesReturnSummaryResponse(UUID id, String returnNo, LocalDate returnDate, UUID branchId, String branchName,
        String customerName, UUID partyId, UUID salesInvoiceId, String salesInvoiceNo, String status,
        String reasonCode, String reasonLabel, int lineCount, String net, Instant postedAt,
        @Schema(description = "Taken back without the bill") boolean noBill) {
}
