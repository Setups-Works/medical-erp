package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "ReplacementNewLine")
public record ReplacementLineRequest(@NotNull UUID returnLineId, @NotNull @Size(max = 20) String qty) {
}
