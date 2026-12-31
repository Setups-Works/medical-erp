package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "Gstr2bLine")
public record Gstr2bLineRequest(@NotBlank @Pattern(regexp = "[0-9]{2}[A-Z0-9]{13}") String gstin, @Size(max = 200) String name,
        @NotBlank @Size(max = 40) String invoiceNo, LocalDate invoiceDate, @NotNull @Schema(type = "string") BigDecimal taxable,
        @NotNull @Schema(type = "string") BigDecimal tax) {
}
