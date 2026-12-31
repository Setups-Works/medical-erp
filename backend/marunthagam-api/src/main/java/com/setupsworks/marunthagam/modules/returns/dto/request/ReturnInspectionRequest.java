package com.setupsworks.marunthagam.modules.returns.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The body of a save: the result and an optional note. */
@Schema(name = "ReturnInspectionRequest")
public record ReturnInspectionRequest(@NotNull @Size(max = 20) String result, @Size(max = 500) String note) {
}
