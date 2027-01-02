package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierOfferLine", description = "itemId empty: say which of our medicines it is. matchedBy: CODE, NAME or PERSON. stockQty empty: not known")
public record SupplierOfferLineResponse(UUID id, int lineNo, String code, String name, String packLabel, String manufacturer,
        UUID itemId, String itemName, String matchedBy, String rate, String discountPct, String schemeBuy,
        String schemeFree, String stockQty) {
}
