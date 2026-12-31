package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "PrintRequest")
public record SalesPrintRequest(@NotBlank(message = "Choose a print layout.") @Size(max = 30) String template) {
}
