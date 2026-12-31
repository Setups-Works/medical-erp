package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Money moved on a gift voucher outside a bill (CRM-09), inside its own transaction: SALE, REFUND or EXPIRE. A voucher that pays a bill is
 * posted with that bill. {@code tender} is null for EXPIRE; {@code label} names the voucher without its code.
 */
public record GiftVoucherPosted(UUID tenantId, UUID branchId, UUID entryId, String kind, BigDecimal amount, String tender, LocalDate on, String label) {
}
