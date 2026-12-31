package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The whole set of values. Limits as in {@link CreateUnitRequest}. */
@Schema(name = "UnitUpdateRequest")
public record UpdateUnitRequest(
        @NotBlank @Pattern(regexp = CreateUnitRequest.CODE, message = CreateUnitRequest.CODE_MESSAGE) String code,
        @NotBlank @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @NotNull Boolean allowsDecimal,
        @NotNull Boolean active) {
}
