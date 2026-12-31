package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

@Schema(name = "CollectionBillRef")
public record CollectionBillRequest(@NotNull UUID customerId, @NotNull UUID invoiceId) {
}
