package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the window and the configured windows. */
@Schema(name = "ExpirySupplierPage")
public record ExpirySupplierPageResponse(List<ExpirySupplierLineResponse> items, int page, int size, long totalItems,
        int totalPages, String window, List<Integer> windows) {
}
