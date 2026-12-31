package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The whole set of values. Limits as in {@link CreateSaltRequest}. */
@Schema(name = "SaltUpdateRequest")
public record UpdateSaltRequest(
        @NotBlank @Size(max = 150) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @NotNull Boolean active) {
}
