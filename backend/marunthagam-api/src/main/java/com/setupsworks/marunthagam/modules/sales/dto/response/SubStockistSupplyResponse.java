package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SubStockistSupply")
public record SubStockistSupplyResponse(UUID invoiceId, String docNo, LocalDate docDate, String taxable, String total) {
}
