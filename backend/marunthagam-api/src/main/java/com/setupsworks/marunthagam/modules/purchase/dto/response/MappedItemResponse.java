package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "MappedItem")
public record MappedItemResponse(String supplierCode, UUID itemId, String itemName, boolean usable) {
}
