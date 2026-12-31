package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Category, therapeutic class and pack unit, each by id or by the name of one that may not exist yet. The id wins;
 * neither clears it.
 */
@Schema(name = "ItemClassification")
public record ItemClassificationRequest(UUID categoryId,
        @Size(max = 100) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String categoryName,
        UUID therapeuticClassId,
        @Size(max = 100) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String therapeuticClassName,
        UUID packUnitId,
        @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packUnitName) {
}
