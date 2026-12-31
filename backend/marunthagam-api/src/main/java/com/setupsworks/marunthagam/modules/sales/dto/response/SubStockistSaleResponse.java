package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockistSale")
public record SubStockistSaleResponse(UUID id, LocalDate docDate, String soldTo, String reference, String notes, String total, String status,
        String cancelReason, List<SubStockistSaleLineResponse> lines, long version) {
}
