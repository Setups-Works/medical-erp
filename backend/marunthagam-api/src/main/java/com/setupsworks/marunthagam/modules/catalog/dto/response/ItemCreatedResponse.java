package com.setupsworks.marunthagam.modules.catalog.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** The saved medicine and its profile (GST in force, barcodes). */
@Schema(name = "Created")
public record ItemCreatedResponse(ItemResponse item, ItemProfileResponse profile) {
}
