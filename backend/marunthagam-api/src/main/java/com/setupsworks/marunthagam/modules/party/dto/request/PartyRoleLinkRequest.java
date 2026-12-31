package com.setupsworks.marunthagam.modules.party.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

@Schema(name = "PartyRoleLinkRequest")
public record PartyRoleLinkRequest(@NotNull(message = "Choose the supplier.") UUID supplierId,
        @NotNull(message = "Choose the customer.") UUID customerId) {
}
