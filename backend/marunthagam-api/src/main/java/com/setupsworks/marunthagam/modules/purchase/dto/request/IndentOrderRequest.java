package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentOrderRequest")
public record IndentOrderRequest(List<UUID> lineIds, UUID supplierId, UUID deliveryBranchId, LocalDate expectedDate,
        String notes, List<IndentOrderRateRequest> rates) {
}
