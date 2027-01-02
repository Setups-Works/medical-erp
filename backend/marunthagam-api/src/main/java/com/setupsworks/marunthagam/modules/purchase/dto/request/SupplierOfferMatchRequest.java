package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

@Schema(name = "SupplierOfferMatchRequest")
public record SupplierOfferMatchRequest(@NotNull UUID itemId) {
}
