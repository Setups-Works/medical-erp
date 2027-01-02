package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierOfferList", description = "unmatched: lines that are not one of our medicines yet. expired: no longer compared. columns: which file column was which field last time")
public record SupplierOfferListResponse(UUID supplierId, String supplierName, LocalDate asOf, LocalDate validTo, boolean expired,
        String fileName, Map<String, String> columns, int lineCount, int unmatched, Instant updatedAt, long version) {
}
