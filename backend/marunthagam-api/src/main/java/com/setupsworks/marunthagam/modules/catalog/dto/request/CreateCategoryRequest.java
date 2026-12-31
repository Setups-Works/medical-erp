package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow item_category (V202612011400): name 1–100, no control characters. */
@Schema(name = "NewCategoryRequest")
public record CreateCategoryRequest(
        @NotBlank @Pattern(regexp = "CATEGORY|THERAPEUTIC_CLASS", message = "Choose category or therapeutic class.")
        String kind,
        UUID parentId,
        @NotBlank @Size(max = 100) @Pattern(regexp = "[^\\p{Cntrl}]*") String name,
        @Size(max = 6) String maxDiscountPct) {
}
