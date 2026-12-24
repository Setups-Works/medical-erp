package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Claims on stock for a document that has not sold it yet (INV-17): a confirmed sales order, a held bill. The caller owns its own
 * transaction and audit. A claim never moves stock; it only lowers what is offered as available (on hand - reserved).
 */
public interface StockReservations {

    String HELD_BILL = "HELD_BILL";
    String SALES_ORDER = "SALES_ORDER";

    /** One medicine and how much of it (free quantity included) the document wants. The same medicine on two lines is summed. */
    record Claim(UUID itemId, BigDecimal qty) {}

    /** Replaces whatever the source reserved before with these claims (recorded even beyond what is available). */
    void reserve(UUID tenantId, UUID branchId, String sourceType, UUID sourceId, String reference, List<Claim> claims, UUID userId);

    /** What is claimed today for the medicine at the branch (active claims, an expired manual hold left out); 0 when none. */
    BigDecimal reservedQty(UUID tenantId, UUID branchId, UUID itemId);

    /** Releases every claim of the source; a source with none is left alone. */
    void release(UUID tenantId, String sourceType, UUID sourceId, String reason, UUID userId);
}
