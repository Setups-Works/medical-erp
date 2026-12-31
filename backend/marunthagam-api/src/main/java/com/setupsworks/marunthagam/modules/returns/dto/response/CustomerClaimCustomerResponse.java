package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CustomerClaimCustomer")
public record CustomerClaimCustomerResponse(UUID id, String code, String name) {
}
