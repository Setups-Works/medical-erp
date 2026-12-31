package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnDetail")
public record PurchaseReturnDetailResponse(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
        PurchaseReturnSupplierResponse supplier, PurchaseReturnInvoiceResponse invoice, String reason, String reasonLabel, String notes,
        String status, String taxableTotal, String cgstTotal, String sgstTotal, String igstTotal,
        String cessTotal, String roundOff, String grandTotal, Instant postedAt, Instant cancelledAt,
        String cancelReason, Instant createdAt, long version, List<PurchaseReturnLineResponse> lines,
        @Schema(description = "The goods come from damaged stock, not from the shelf") boolean fromDamaged) {
}
