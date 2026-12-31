package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementLine")
public record ReplacementLineResponse(UUID id, int lineNo, UUID returnId, String returnNo, UUID itemId, String itemName, String qtyDue, String qtyReplaced, String remaining) {
}
