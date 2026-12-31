package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.UUID;

/** {@code saleType}: RETAIL or WHOLESALE; null or blank = both. {@code onCredit}: only what was left on a customer's account. */
public record SalesInvoiceFilter(String q, String status, String saleType, UUID partyId, UUID branchId, LocalDate from, LocalDate to, boolean onCredit) {
}
