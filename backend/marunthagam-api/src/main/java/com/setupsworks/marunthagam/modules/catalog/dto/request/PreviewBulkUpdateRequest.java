package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/**
 * The kind of master, which of them, and the new value per field (blank or null clears it); each value is checked against
 * the Edit medicine form's rules.
 */
@Schema(name = "PreviewRequest")
public record PreviewBulkUpdateRequest(
        @NotBlank @Size(max = 30) String entity,
        @Valid BulkFilterRequest filter,
        @NotEmpty Map<String, String> changes) {
}
