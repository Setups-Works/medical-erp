package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.UUID;

/** What the list of sales orders is narrowed to; every one is optional. {@code incoming}: only the sources set up as incoming. */
public record SalesOrderFilter(String status, UUID customerId, UUID branchId, String q, LocalDate from, LocalDate to,
        String source, boolean incoming) {
}
