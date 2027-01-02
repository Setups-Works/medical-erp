package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderDetail")
public record OrderDetailResponse(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
        OrderSupplierResponse supplier, LocalDate expectedDate, String notes, String status, String subtotal,
        Instant issuedAt, Instant cancelledAt, String cancelReason, Instant createdAt, long version,
        List<OrderLineResponse> lines) {
}
