package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only discount figures for other modules (the discount report in reporting). Only POSTED invoices count, and
 * only rows where a discount was actually given. No permission check here; the caller's module does that.
 */
public interface SalesDiscountHistory {

    /** Every filter is optional. {@code q} (trimmed, 2+ letters) matches the medicine name or code (items) or the user's name (users). */
    record DiscountFilter(UUID branchId, LocalDate from, LocalDate to, String q) {
    }

    /** Line discounts of one medicine: what was given off, against the value before discount (qty x rate). */
    record ItemDiscountRow(UUID itemId, String itemCode, String itemName, long lineCount, long invoiceCount,
            BigDecimal gross, BigDecimal discount) {
    }

    /** Invoice discounts of one user (who created the bill); {@code userId} is null for bills with no recorded user. */
    record UserDiscountRow(UUID userId, String userName, long invoiceCount, BigDecimal gross, BigDecimal discount) {
    }

    /** Biggest discount first. */
    List<ItemDiscountRow> byItem(UUID tenantId, DiscountFilter filter, int offset, int limit);

    long byItemCount(UUID tenantId, DiscountFilter filter);

    List<UserDiscountRow> byUser(UUID tenantId, DiscountFilter filter, int offset, int limit);

    long byUserCount(UUID tenantId, DiscountFilter filter);
}
