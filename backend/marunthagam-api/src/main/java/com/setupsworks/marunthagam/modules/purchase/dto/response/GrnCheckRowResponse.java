package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GrnCheckRow")
public record GrnCheckRowResponse(UUID itemId, String itemCode, String itemName, String batchNo, String expected,
        String scanned, String outcome, List<String> racks) {
}
