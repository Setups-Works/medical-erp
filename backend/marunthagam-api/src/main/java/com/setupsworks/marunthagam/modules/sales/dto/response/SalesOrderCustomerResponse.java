package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesOrderCustomer")
public record SalesOrderCustomerResponse(UUID id, String code, String name) {
}
