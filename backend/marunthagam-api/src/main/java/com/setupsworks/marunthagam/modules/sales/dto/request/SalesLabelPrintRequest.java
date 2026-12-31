package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(name = "LabelPrintRequest")
public record SalesLabelPrintRequest(
        @NotEmpty(message = "Choose at least one medicine.")
        @Size(max = 100) List<@NotNull @Positive Integer> lineNos) {
}
