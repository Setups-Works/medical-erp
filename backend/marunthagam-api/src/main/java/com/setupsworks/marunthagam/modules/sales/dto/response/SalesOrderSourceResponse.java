package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesOrderSourceOption")
public record SalesOrderSourceResponse(String code, String label) {
}
