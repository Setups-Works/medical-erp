package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DeliveryChallanCustomer")
public record DeliveryChallanCustomerResponse(UUID id, String code, String name) {
}
