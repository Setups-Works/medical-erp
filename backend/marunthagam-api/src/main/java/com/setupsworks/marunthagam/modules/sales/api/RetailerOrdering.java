package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The distributor's side of online ordering (MKT-03): what a linked retailer sees and pays, and the sales order their
 * purchase order arrives as. Runs as the distributor's business ({@code TenantContext}) without a signed-in person, so
 * there is no permission check here: the caller has checked that the two businesses are linked.
 */
public interface RetailerOrdering {

    /** The {@code order_source} codes of these orders: a linked business on Marunthagam, or the retailer portal (WHS-10). */
    String SOURCE = "MENO";
    String PORTAL = "PORTAL";
    /** Taken by a salesman at the shop (MOB-02). Staff may also type it on the sales order page. */
    String VISIT = "VISIT";
    /** Only this interface can create an order with one of these. */
    Set<String> ONLINE_SOURCES = Set.of(SOURCE, PORTAL);

    /** {@code qty} null: only the price, no free quantity. */
    record Ask(UUID itemId, BigDecimal qty) {
    }

    /**
     * Rate before GST and the single best discount. {@code rate} null: not on the customer's price list, so it can't be
     * ordered online. {@code available}: sellable stock less what is reserved, never below 0.
     */
    record Quote(UUID itemId, BigDecimal rate, BigDecimal discountPct, String discountName, BigDecimal freeQty,
            String freeScheme, BigDecimal available) {
    }

    /** Same order as {@code asks}. {@code offers}: bill-value schemes in words, settled on the invoice. */
    record Quotes(List<Quote> lines, List<String> offers) {
    }

    record Line(UUID itemId, BigDecimal qty, BigDecimal freeQty, BigDecimal rate, BigDecimal discountPct) {
    }

    record Placed(UUID id, String docNo) {
    }

    /** One line of an order as the customer sees it. */
    record OrderLine(String itemCode, String itemName, BigDecimal qty, BigDecimal freeQty, BigDecimal rate,
            BigDecimal discountPct, BigDecimal amount) {
    }

    /** The customer's own order, whichever way it came in. {@code lines} is empty in a list. */
    record OrderView(UUID id, String docNo, LocalDate docDate, LocalDate expectedDate, String source, String status,
            String notes, String cancelReason, BigDecimal total, int lineCount, List<OrderLine> lines) {
    }

    record OrderPage(List<OrderView> items, long totalItems) {
    }

    Quotes quote(UUID branchId, UUID customerId, List<Ask> asks);

    /** A draft order in the Retailer orders inbox. Repeating the key returns the first one. {@code source}: one of {@link #ONLINE_SOURCES} or {@link #VISIT}. */
    Placed place(String source, UUID branchId, UUID customerId, LocalDate expectedDate, String notes, List<Line> lines, UUID key);

    /** The order made with this key, if any. */
    Optional<Placed> placed(UUID key);

    /** This customer's orders, newest first. */
    OrderPage orders(UUID customerId, int page, int size);

    /** Empty when it is another customer's. */
    Optional<OrderView> order(UUID customerId, UUID orderId);

    /** Cancels a draft the retailer took back; false when it was already confirmed or cancelled. */
    boolean withdraw(UUID orderId, String reason);
}
