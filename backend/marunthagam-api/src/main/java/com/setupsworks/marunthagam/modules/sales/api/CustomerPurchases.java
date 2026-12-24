package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Read-only feed of one customer's POSTED sales invoices for the customer history page (CRM-01, in reporting). Drafts
 * and cancelled invoices never appear and neither do walk-in bills (no customer on the bill). Every call is limited to
 * {@code branchIds}, the branches the viewer works at (an empty collection answers nothing). No permission check: the
 * caller's module does that.
 */
public interface CustomerPurchases {

    /** {@code total} is the invoice's grand total (a snapshot on the document); {@code paymentMode} is its stored label, or null. */
    record Bill(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, BigDecimal total,
            String paymentMode) {
    }

    /** {@code filteredTotal} is the sum of the grand totals of every bill matching the filter, not only this page. */
    record BillPage(List<Bill> items, long totalItems, BigDecimal filteredTotal) {
    }

    /** All posted bills of the customer: how many, their total, the first and last invoice date (null when none). */
    record BillTotals(long count, BigDecimal total, LocalDate firstDate, LocalDate lastDate) {
    }

    /** One medicine on one invoice date; {@code itemName} is the name printed on the bill then (a snapshot). */
    record PurchasedItem(UUID itemId, String itemName, LocalDate docDate) {
    }

    BillTotals totals(UUID tenantId, UUID customerId, Collection<UUID> branchIds);

    /** Newest first (date, then id). {@code from} / {@code to} are inclusive and optional. */
    BillPage bills(UUID tenantId, UUID customerId, Collection<UUID> branchIds, LocalDate from, LocalDate to, int offset,
            int limit);

    /** Ids of every posted bill of the customer, for modules that hold a link to an invoice (prescriptions). */
    List<UUID> invoiceIds(UUID tenantId, UUID customerId, Collection<UUID> branchIds);

    /**
     * The medicines bought on posted bills dated {@code from} to {@code to} (inclusive): one row per medicine per
     * invoice date, however many bills or lines that day. Oldest first.
     */
    List<PurchasedItem> purchasedItems(UUID tenantId, UUID customerId, Collection<UUID> branchIds, LocalDate from,
            LocalDate to);
}
