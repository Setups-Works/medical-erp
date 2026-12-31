package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "ReplacementCreateRequest")
public record ReplacementCreateRequest(@NotNull UUID customerId, @Size(max = 300) String notes, @NotEmpty @Valid List<ReplacementLineRequest> lines) {
}
