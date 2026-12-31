package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DispatchCheckRow")
public record DispatchCheckRowResponse(UUID itemId, String itemCode, String itemName, String expected, String scanned,
        String outcome) {
}
