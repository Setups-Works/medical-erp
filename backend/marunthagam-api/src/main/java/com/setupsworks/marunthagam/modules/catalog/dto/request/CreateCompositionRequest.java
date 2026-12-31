package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Limits follow composition_line (V202612011600): strength above zero with up to 3 decimals (9 integer digits). */
@Schema(name = "NewCompositionRequest")
public record CreateCompositionRequest(@NotEmpty @Size(max = 10) List<@Valid Line> lines) {

    @Schema(name = "CompositionLineRequest")
    public record Line(
            @NotNull UUID saltId,
            @NotNull @DecimalMin(value = "0", inclusive = false, message = "Strength must be more than zero.")
            @Digits(integer = 9, fraction = 3, message = "Use up to 9 digits and 3 decimals.") BigDecimal strength,
            @NotBlank @Size(max = 50) String unit) {
    }
}
