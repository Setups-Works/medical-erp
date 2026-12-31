package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesCreditNoteDetail")
public record SalesCreditNoteDetailResponse(UUID id, String creditNoteNo, LocalDate noteDate, UUID branchId, String branchName,
        UUID fyId, UUID partyId, String customerName, String customerGstin, SalesCreditNoteReturnResponse salesReturn,
        SalesCreditNoteInvoiceResponse invoice, String settleMode, String settleLabel, String notes, String status,
        String taxableTotal, String cgstTotal, String sgstTotal, String igstTotal, String cessTotal,
        String roundOff, String net, Instant postedAt, Instant cancelledAt, String cancelReason,
        Instant createdAt, long version) {
}
