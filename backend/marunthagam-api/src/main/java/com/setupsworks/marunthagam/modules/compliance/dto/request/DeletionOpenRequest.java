package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "DeletionOpenRequest")
public record DeletionOpenRequest(@NotNull(message = "Choose the customer.") UUID customerId, @Size(max = 500) String note) {
}
