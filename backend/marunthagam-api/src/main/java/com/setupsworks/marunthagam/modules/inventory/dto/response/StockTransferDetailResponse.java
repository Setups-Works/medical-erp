package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockTransferDetail")
public record StockTransferDetailResponse(UUID id, UUID fromBranchId, String fromBranchName, UUID toBranchId, String toBranchName,
        String docNo, LocalDate docDate, String status, String notes, UUID indentId, Instant dispatchedAt,
        Instant receivedAt, Instant cancelledAt, String cancelReason, long version, List<StockTransferLineResponse> lines,
        StockTransferSiteResponse from, StockTransferSiteResponse to, String totalValue, String supply, boolean taxInvoiceNeeded, String taxInvoiceNo) {
}
