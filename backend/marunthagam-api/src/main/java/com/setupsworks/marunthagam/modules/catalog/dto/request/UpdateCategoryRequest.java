package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The whole set of values. The kind and the parent can't change. */
@Schema(name = "CategoryUpdateRequest")
public record UpdateCategoryRequest(
        @NotBlank @Size(max = 100) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @NotNull Boolean active,
        @Size(max = 6) String maxDiscountPct) {
}
