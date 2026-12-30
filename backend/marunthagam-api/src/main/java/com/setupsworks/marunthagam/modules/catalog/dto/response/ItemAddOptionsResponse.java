package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the Add medicine form picks from (rule 13: all of it from the API). */
@Schema(name = "AddOptions")
public record ItemAddOptionsResponse(List<ManufacturerOptionResponse> manufacturers, List<String> dosageForms,
        List<ScheduleOptionResponse> schedules, List<OptionResponse> departments, List<OptionResponse> natures,
        List<CategoryOption> categories, List<CategoryOption> therapeuticClasses,
        List<NamedOption> storageConditions, List<UnitOption> units, List<TaxRateOption> taxRates, int maxBarcodes,
        int maxImages, long maxImageBytes) {

    @Schema(name = "NamedOption")
    public record NamedOption(UUID id, String name) {
    }

    /** {@code parentId} is null for a top-level group; the list is top level first, sub-groups under their parent. */
    @Schema(name = "CategoryOption")
    public record CategoryOption(UUID id, String name, UUID parentId) {
    }

    @Schema(name = "UnitOption")
    public record UnitOption(UUID id, String code, String name, boolean allowsDecimal) {
    }

    @Schema(name = "TaxRateOption")
    public record TaxRateOption(UUID id, String rate, String cess, String label) {
    }
}
