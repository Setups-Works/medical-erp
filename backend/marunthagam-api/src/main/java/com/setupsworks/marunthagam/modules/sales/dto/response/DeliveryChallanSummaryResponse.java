package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryChallanSummary")
public record DeliveryChallanSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        UUID orderId, String orderNo, UUID customerId, String customerName, String status, int parcels,
        int lineCount, String transporterName, String vehicleNo, String lrNo, Instant dispatchedAt,
        Instant deliveredAt, long version, UUID invoiceId, String invoiceNo) {
}
