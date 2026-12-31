package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sends stock from one branch to another (INV-08 core, used by chain indents, PUR-20). The caller checks permission and
 * the user's branch access; inventory takes the stock out batch by batch, earliest expiry first, in the caller's
 * transaction, and the receiving branch confirms later (the transfer is in transit until then).
 */
public interface StockTransfers {

    record Request(UUID itemId, BigDecimal qty) {
    }

    /** What was sent: the transfer and, per requested item, how many units left (always the whole quantity asked). */
    record Sent(UUID transferId, String docNo, Map<UUID, BigDecimal> sentByItem) {
    }

    /** {@code docNo} and {@code status} (IN_TRANSIT, RECEIVED, CANCELLED) of each transfer asked for; unknown ids are left out. */
    record Brief(UUID id, String docNo, String status, UUID toBranchId) {
    }

    /**
     * Refuses with 409 INVENTORY_INSUFFICIENT_STOCK when the sending branch does not hold enough unexpired, active stock
     * of a medicine. {@code indentId} is stored on the transfer so the indent can find it.
     */
    Sent dispatch(UUID tenantId, UUID fromBranchId, UUID toBranchId, UUID indentId, List<Request> lines, String notes,
            UUID userId);

    List<Brief> briefs(UUID tenantId, Collection<UUID> transferIds);
}
