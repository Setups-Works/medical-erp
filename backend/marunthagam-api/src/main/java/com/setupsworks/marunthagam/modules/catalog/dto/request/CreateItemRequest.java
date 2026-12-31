package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.BarcodeRules;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Every value of a new medicine. Text limits are the Edit medicine form's ({@link ItemFieldRules}); only the name is
 * required. {@code active}, {@code barcodeEnabled} and {@code batchEnabled} default to true.
 */
@Schema(name = "ItemCreateRequest")
public record CreateItemRequest(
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
        Boolean active,
        @Size(max = 50) String department,
        @Size(max = 50) String nature,
        UUID categoryId,
        @Size(max = 100) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String categoryName,
        UUID therapeuticClassId,
        @Size(max = 100) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String therapeuticClassName,
        UUID storageConditionId,
        UUID packUnitId,
        @Size(max = ItemFieldRules.NAME_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String packUnitName,
        UUID looseUnitId,
        UUID taxRateId,
        Boolean taxInclusive,
        @Min(value = 1, message = ItemFieldRules.MONTHS_MESSAGE) @Max(value = ItemFieldRules.MONTHS_MAX, message = ItemFieldRules.MONTHS_MESSAGE) Integer shelfLifeMonths,
        @Min(value = 1, message = ItemFieldRules.MONTHS_MESSAGE) @Max(value = ItemFieldRules.MONTHS_MAX, message = ItemFieldRules.MONTHS_MESSAGE) Integer warrantyMonths,
        Boolean barcodeEnabled,
        Boolean batchEnabled,
        @Size(max = ItemFieldRules.REMARKS_MAX) @Pattern(regexp = ItemFieldRules.NO_CONTROL) String remarks,
        @Size(max = 20, message = "Add up to 20 barcodes.") List<@NotBlank(message = BarcodeRules.REQUIRED_MESSAGE) @Size(max = 60)
                @Pattern(regexp = BarcodeRules.CODE, message = BarcodeRules.CODE_MESSAGE) String> barcodes,
        Boolean generateBarcode,
        @Pattern(regexp = "^(DDID|SEED)[A-Z0-9]{4,20}$", message = "That isn't a medicine reference id.") String referenceId,
        @Valid ItemDefaultsRequest defaults) {
}
