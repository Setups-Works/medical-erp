package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.UUID;

/** What the price analysis may be narrowed to; every part is optional. */
public record PriceAnalysisFilter(UUID supplierId, UUID branchId, LocalDate from, LocalDate to, String q) {
}
