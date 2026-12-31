package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

@Schema(name = "ReplacementSupplyRequest")
public record ReplacementSupplyRequest(@NotNull UUID invoiceId, @NotEmpty @Valid List<ReplacementSupplyLineRequest> lines) {
}
