package com.setupsworks.marunthagam.modules.inventory.dto.request;

import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategoryRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The values a change sets; the code is not among them. */
@Schema(name = "BatchCategoryUpdateRequest")
public record BatchCategoryUpdateRequest(
        @NotBlank @Size(max = BatchCategoryRules.NAME_MAX) @Pattern(regexp = BatchCategoryRules.NO_CONTROL) String name,
        @Size(max = BatchCategoryRules.DESCRIPTION_MAX) @Pattern(regexp = BatchCategoryRules.NO_CONTROL) String description,
        @NotNull Boolean active) {
}
