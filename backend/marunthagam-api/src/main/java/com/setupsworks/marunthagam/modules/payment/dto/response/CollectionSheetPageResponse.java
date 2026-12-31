package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CollectionSheetPage")
public record CollectionSheetPageResponse(List<Summary> items, int page, int size, long totalItems, int totalPages) {

    @Schema(name = "CollectionSheetSummary")
    public record Summary(UUID id, UUID branchId, String branchName, String docNo, LocalDate sheetDate, UUID salesmanId,
            String salesmanName, String status, int lineCount, String assigned, String collected, String remaining,
            long version) {
    }
}
