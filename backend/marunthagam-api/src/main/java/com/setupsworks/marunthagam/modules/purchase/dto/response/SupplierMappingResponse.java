package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code maxItems}: the most item codes one save may carry. */
@Schema(name = "SupplierMapping")
public record SupplierMappingResponse(List<ImportFieldResponse> fields, Map<String, String> columns, List<MappedItemResponse> items,
        int maxItems) {
}
