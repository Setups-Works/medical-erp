package com.setupsworks.marunthagam.modules.inventory.dto.request;

import com.setupsworks.marunthagam.modules.inventory.domain.BatchCategoryRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow batch_category (V202612141200): code 1-30, name 1-100, description up to 300, no control characters. */
@Schema(name = "BatchCategoryCreateRequest")
public record BatchCategoryCreateRequest(
        @NotBlank @Pattern(regexp = BatchCategoryRules.CODE_PATTERN, message = BatchCategoryRules.CODE_MESSAGE) String code,
        @NotBlank @Size(max = BatchCategoryRules.NAME_MAX) @Pattern(regexp = BatchCategoryRules.NO_CONTROL) String name,
        @Size(max = BatchCategoryRules.DESCRIPTION_MAX) @Pattern(regexp = BatchCategoryRules.NO_CONTROL) String description) {
}
