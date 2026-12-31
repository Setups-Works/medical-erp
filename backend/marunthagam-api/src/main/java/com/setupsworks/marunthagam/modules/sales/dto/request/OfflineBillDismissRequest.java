package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "OfflineBillDismiss")
public record OfflineBillDismissRequest(@NotBlank @Size(max = 300) String resolution) {
}
