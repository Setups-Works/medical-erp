package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockVoucherDetail")
public record StockVoucherDetailResponse(UUID id, String docNo, LocalDate docDate, String direction, String reasonCode, String reasonLabel, UUID branchId, String branchName,
        String partyName, String reference, String notes, String status, Instant reversedAt, String reverseReason, long version, List<StockVoucherLineResponse> lines) {
}
