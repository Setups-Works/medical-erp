package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DebitNoteDetail")
public record DebitNoteDetailResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        DebitNoteSupplierResponse supplier, DebitNoteReturnResponse purchaseReturn, String notes, String status,
        String taxableTotal, String cgstTotal, String sgstTotal, String igstTotal, String cessTotal,
        String roundOff, String grandTotal, Instant postedAt, Instant cancelledAt, String cancelReason,
        Instant createdAt, long version) {
}
