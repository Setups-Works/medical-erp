package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CollectionCustomer", description = "A customer the signed-in field collector may take money from")
public record CollectionCustomerResponse(UUID id, String name, String phone, String route) {
}
