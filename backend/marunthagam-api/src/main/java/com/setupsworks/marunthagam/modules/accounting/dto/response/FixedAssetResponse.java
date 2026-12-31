package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "FixedAsset")
public record FixedAssetResponse(UUID id, String name, String assetClass, LocalDate purchaseDate, String cost,
        String salvage, String method, String ratePct, String bookValue, List<Year> schedule) {

    /** {@code booked}: the year's depreciation is in the books. */
    @Schema(name = "DepreciationYear")
    public record Year(int fyYear, String opening, String depreciation, String closing, boolean booked) {
    }
}
