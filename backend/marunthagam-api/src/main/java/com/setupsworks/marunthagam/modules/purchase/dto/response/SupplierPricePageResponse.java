package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the supplier the list is about. */
@Schema(name = "SupplierPricePage")
public record SupplierPricePageResponse(PriceSupplierResponse supplier, List<SupplierPriceResponse> items, int page,
        int size, long totalItems, int totalPages) {
}
