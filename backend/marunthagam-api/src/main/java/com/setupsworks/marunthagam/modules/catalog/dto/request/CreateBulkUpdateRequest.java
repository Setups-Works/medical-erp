package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** What was previewed; {@code expectedCount} is the previewed number of medicines that would change. */
@Schema(name = "CreateRequest")
public record CreateBulkUpdateRequest(
        @NotBlank @Size(max = 30) String entity,
        @Valid BulkFilterRequest filter,
        @NotEmpty Map<String, String> changes,
        @NotNull @Min(1) Integer expectedCount) {
}
