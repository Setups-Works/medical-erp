package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockStatementPage")
public record StockStatementPageResponse(String month, LocalDate from, LocalDate to, boolean inProgress, List<StockStatementRowResponse> items,
        StockStatementTotalsResponse totals, int page, int size, long totalItems, int totalPages) {
}
