package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryChallanDetail")
public record DeliveryChallanDetailResponse(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
        UUID orderId, String orderNo, DeliveryChallanCustomerResponse customer, String status, int parcels, String notes,
        UUID transporterId, String transporterName, String vehicleNo, String lrNo, LocalDate lrDate,
        Instant packedAt, Instant dispatchedAt, Instant deliveredAt, String receivedBy, Instant cancelledAt,
        String cancelReason, long version, List<DeliveryChallanLineResponse> lines, List<String> checkers, UUID invoiceId,
        String invoiceNo) {
}
