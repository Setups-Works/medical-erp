package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A barcode and the medicine it finds. */
@Schema(name = "BarcodeView")
public record BarcodeResponse(UUID id, String code, String kind, String kindLabel, UUID itemId, String itemName,
        String itemCode, boolean itemActive, Instant createdAt) {
}
