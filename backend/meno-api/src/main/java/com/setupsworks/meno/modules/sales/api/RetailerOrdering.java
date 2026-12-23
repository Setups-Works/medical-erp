package com.setupsworks.meno.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The distributor's side of online ordering (MKT-03): what a linked retailer sees and pays, and the sales order their
 * purchase order arrives as. Runs as the distributor's business ({@code TenantContext}) without a signed-in person, so
 * there is no permission check here: the caller has checked that the two businesses are linked.
 */
public interface RetailerOrdering {

    /** The {@code order_source} code of these orders. Only this interface can create one. */
    String SOURCE = "MENO";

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

    Quotes quote(UUID branchId, UUID customerId, List<Ask> asks);

    /** A draft order in the Retailer orders inbox. Repeating the key returns the first one. */
    Placed place(UUID branchId, UUID customerId, LocalDate expectedDate, String notes, List<Line> lines, UUID key);

    /** Cancels a draft the retailer took back; false when it was already confirmed or cancelled. */
    boolean withdraw(UUID orderId, String reason);
}
