package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ShipmentRow")
public record ShipmentRowResponse(UUID id, String docNo, LocalDate docDate, String orderNo, String customerName, String stage, int parcels, String lrNo, String transporterName, String vehicleNo, java.time.Instant since, int days,
        boolean late) {
}
