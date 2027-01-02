package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Quantities and rates are decimal strings; a null means "not known", never zero. */
@Schema(name = "ReorderRow")
public record ReorderRowResponse(UUID itemId, String itemCode, String itemName, String onHand, String onOrder,
        String minQty, String maxQty, String soldQty, String avgDailySale, String reorderPoint, String computedMin,
        String computedMax, String suggestedQty, UUID supplierId, String supplierName, String rate,
        UUID shortBookId, long shortBookVersion, List<String> reasons) {
}
