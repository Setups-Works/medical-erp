package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.UUID;

/** {@code saleType}: RETAIL or WHOLESALE; null or blank = both. */
public record SalesInvoiceFilter(String q, String status, String saleType, UUID partyId, UUID branchId, LocalDate from, LocalDate to) {
}
