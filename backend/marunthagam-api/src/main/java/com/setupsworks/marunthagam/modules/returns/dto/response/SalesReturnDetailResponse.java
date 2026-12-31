package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnDetail")
public record SalesReturnDetailResponse(UUID id, String returnNo, LocalDate returnDate, UUID branchId, String branchName,
        UUID fyId, UUID partyId, String customerName, SalesReturnInvoiceResponse invoice, String reasonCode,
        String reasonLabel, String notes, String status, String taxableTotal, String cgstTotal,
        String sgstTotal, String igstTotal, String cessTotal, String roundOff, String net, Instant postedAt,
        Instant cancelledAt, String cancelReason, Instant createdAt, long version, List<SalesReturnLineResponse> lines, SalesReturnExchangeResponse exchange,
        @Schema(description = "Taken back without the bill: no GST is reversed") boolean noBill) {
}
