package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EwayBillDetail")
public record EwayBillDetailResponse(UUID id, UUID invoiceId, String docNo, LocalDate docDate, String customerName, String buyerGstin, String value, String status, String transportMode, String vehicleType, String vehicleNo,
        String transporterGstin, String transporterName, String transDocNo, LocalDate transDocDate, int distanceKm, int validityDays, String ewbNo, LocalDate generatedOn, LocalDate validUntil,
        java.time.Instant cancelledAt, String cancelReason, long version) {
}
