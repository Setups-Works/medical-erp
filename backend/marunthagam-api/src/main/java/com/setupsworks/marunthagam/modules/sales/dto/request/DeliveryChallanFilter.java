package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.LocalDate;
import java.util.UUID;

/** What the list of delivery challans is narrowed to; every one is optional. */
public record DeliveryChallanFilter(String status, UUID customerId, UUID branchId, UUID orderId, String q, LocalDate from,
        LocalDate to) {
}
