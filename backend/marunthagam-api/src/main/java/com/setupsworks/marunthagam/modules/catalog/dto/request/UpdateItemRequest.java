package com.setupsworks.marunthagam.modules.catalog.dto.request;

import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Every editable value of a medicine (PUT replaces them all). Limits follow the item table's columns and constraints
 * (V202611301000); text has no control characters. {@code packQuantity} is a decimal string with up to 3 decimals (loose
 * units). {@code schedule} is a code from the options, or blank while it isn't confirmed. Without
 * {@code classification} the category, therapeutic class and pack unit stay as they are.
 */
@Schema(name = "ItemUpdateRequest")
public record UpdateItemRequest(
        @Size(max = ItemFieldRules.CODE_MAX) @Pattern(regexp = ItemFieldRules.CODE,
                message = ItemFieldRules.CODE_MESSAGE) String code,
        @NotBlank @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String name,
        @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String printName,
        @Size(max = ItemFieldRules.BRAND_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String brand,
        @Size(max = ItemFieldRules.GENERIC_NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String genericName,
        @Size(max = ItemFieldRules.COMPOSITION_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String composition,
        @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String manufacturerName,
        @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String marketedBy,
        @Size(max = ItemFieldRules.DOSAGE_FORM_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String dosageForm,
        @Size(max = ItemFieldRules.PACK_TYPE_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packType,
        @Pattern(regexp = ItemFieldRules.PACK_QUANTITY, message = ItemFieldRules.PACK_QUANTITY_MESSAGE) String packQuantity,
        @Size(max = ItemFieldRules.PACK_LABEL_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packLabel,
        @Size(max = ItemFieldRules.SCHEDULE_MAX) String schedule,
        Boolean rxRequired,
        @Pattern(regexp = ItemFieldRules.HSN, message = ItemFieldRules.HSN_MESSAGE) String hsnCode,
        @NotNull Boolean active,
        @Pattern(regexp = "^(DDID|SEED)[A-Z0-9]{4,20}$", message = "That isn't a medicine reference id.") String referenceId,
        @Valid ItemClassificationRequest classification) {
}
