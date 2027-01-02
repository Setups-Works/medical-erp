package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.UUID;

/** What the note list may be narrowed to; every part is optional. */
public record GoodsReceiptFilter(String status, UUID supplierId, UUID branchId, String q, LocalDate from,
        LocalDate to) {
}
