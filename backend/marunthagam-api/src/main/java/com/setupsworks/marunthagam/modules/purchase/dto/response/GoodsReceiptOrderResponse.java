package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A purchase order the note received goods against. */
@Schema(name = "GoodsReceiptOrder")
public record GoodsReceiptOrderResponse(UUID id, String docNo) {
}
