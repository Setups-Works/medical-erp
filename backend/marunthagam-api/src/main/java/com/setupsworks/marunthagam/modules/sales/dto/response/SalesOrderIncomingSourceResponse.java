package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesOrderIncomingSource")
public record SalesOrderIncomingSourceResponse(String code, String label, boolean incoming) {
}
