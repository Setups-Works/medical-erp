package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A bundle / kit found by name, code or barcode. Adding it to the bill adds one line per component, so stock comes off the components. {@code sellable}: every component has stock here. */
@Schema(name = "PosBundle")
public record PosBundleResponse(UUID id, String code, String name, boolean barcodeMatch, boolean sellable, List<PosBundlePartResponse> parts) {
}
