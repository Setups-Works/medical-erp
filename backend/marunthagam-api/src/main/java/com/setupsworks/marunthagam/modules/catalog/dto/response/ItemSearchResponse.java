package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The best matches of the type-ahead search. */
@Schema(name = "ItemHits")
public record ItemSearchResponse(List<Hit> items) {

    @Schema(name = "Hit")
    public record Hit(UUID id, String code, String name, String genericName, String composition,
            String manufacturerName, String packLabel, String schedule, Boolean rxRequired, boolean discontinued,
            boolean barcodeMatch) {
    }
}
