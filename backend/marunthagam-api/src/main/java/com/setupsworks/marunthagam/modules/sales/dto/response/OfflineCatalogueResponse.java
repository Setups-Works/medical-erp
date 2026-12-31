package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OfflineCatalogue")
public record OfflineCatalogueResponse(Instant generatedAt, LocalDate businessDate, UUID tenantId, UUID userId, UUID branchId,
        String branchName, boolean mrpInclusive, boolean roundToRupee, boolean looseSale, boolean fefoDefault,
        boolean fefoOverride, int expiryBlockDays, String safetyMode, boolean confirmSafety, int refreshSeconds,
        int maxAgeHours, List<OfflineOptionResponse> tenders, List<OfflineOptionResponse> genders, List<OfflineItemResponse> items, List<OfflineSaltPairResponse> interactions,
        boolean truncated, String upiId, String upiName) {
/** What goes with the changed parts. */
    public OfflineCatalogueResponse withoutItems() {
        return new OfflineCatalogueResponse(generatedAt, businessDate, tenantId, userId, branchId, branchName, mrpInclusive, roundToRupee,
                looseSale, fefoDefault, fefoOverride, expiryBlockDays, safetyMode, confirmSafety, refreshSeconds, maxAgeHours,
                tenders, genders, List.of(), interactions, truncated, upiId, upiName);
    }
}
