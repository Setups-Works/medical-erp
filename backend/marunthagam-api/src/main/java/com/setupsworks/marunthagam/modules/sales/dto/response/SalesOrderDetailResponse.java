package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesOrderDetail")
public record SalesOrderDetailResponse(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
        SalesOrderCustomerResponse customer, String source, LocalDate expectedDate, String notes, String status,
        String subtotal, String creditExposure, boolean creditOverrideUsed, Instant confirmedAt, Instant cancelledAt, String cancelReason, Instant createdAt, long version,
        List<SalesOrderLineResponse> lines) {
}
