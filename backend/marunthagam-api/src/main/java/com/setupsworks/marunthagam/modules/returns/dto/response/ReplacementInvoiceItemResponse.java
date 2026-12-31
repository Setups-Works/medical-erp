package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementInvoiceItem")
public record ReplacementInvoiceItemResponse(UUID itemId, String itemName, String free) {
}
