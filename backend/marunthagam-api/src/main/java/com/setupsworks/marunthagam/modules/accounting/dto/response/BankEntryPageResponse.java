package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BankEntryPage")
public record BankEntryPageResponse(List<BankEntryResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
