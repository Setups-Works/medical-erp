package com.setupsworks.marunthagam.modules.catalog.dto.request;

import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The reason is optional. */
@Schema(name = "RejectRequest")
public record RejectBulkUpdateRequest(@Size(max = 200) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String reason) {
}
