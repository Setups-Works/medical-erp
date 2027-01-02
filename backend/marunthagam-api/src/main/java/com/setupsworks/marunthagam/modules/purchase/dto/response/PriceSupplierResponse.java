package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PriceSupplier")
public record PriceSupplierResponse(UUID id, String code, String name, boolean active) {
}
