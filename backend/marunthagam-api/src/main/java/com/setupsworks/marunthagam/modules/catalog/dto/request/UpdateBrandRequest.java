package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The whole set of values: an empty company clears it. Limits as in {@link CreateBrandRequest}. */
@Schema(name = "BrandUpdateRequest")
public record UpdateBrandRequest(
        @NotBlank @Size(max = 120) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        UUID manufacturerId,
        UUID marketerId,
        @NotNull Boolean active) {
}
