package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One medicine's barcodes with the most it may carry. */
@Schema(name = "ItemBarcodes")
public record ItemBarcodesResponse(UUID itemId, String itemName, int max, List<BarcodeResponse> items) {
}
