package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PosSafetyRequest")
public record PosSafetyRequest(UUID partyId, @NotEmpty @Size(max = 100) List<@NotNull UUID> itemIds) {
}
