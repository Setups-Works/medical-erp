package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockist")
public record SubStockistResponse(UUID id, UUID customerId, String name, LocalDate startDate, String commissionPercent, String territory,
        String notes, boolean active, long version) {
}
