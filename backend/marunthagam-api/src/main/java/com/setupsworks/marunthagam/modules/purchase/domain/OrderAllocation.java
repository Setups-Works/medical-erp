package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Shares what one goods received note received among the open order lines it was made for (PUR-19).
 *
 * <p>⚠ Rules set here, Prakalya to confirm: what counts against an order is received less damaged (free goods were not
 * ordered, damaged goods are still owed); the same medicine on several orders fills the oldest order first; anything over
 * what is pending, and any medicine not on the orders, stays unallocated.
 */
public final class OrderAllocation {

    /** A received line: its number on the note, the medicine and the quantity that counts. */
    public record Received(int lineNo, UUID itemId, BigDecimal qty) {
    }

    /** An open order line, given oldest order first. */
    public record Pending(UUID orderId, UUID orderLineId, UUID itemId, BigDecimal pendingQty) {
    }

    public record Share(int lineNo, UUID orderId, UUID orderLineId, BigDecimal qty) {
    }

    private OrderAllocation() {
    }

    public static List<Share> allocate(List<Received> received, List<Pending> pending) {
        BigDecimal[] left = pending.stream().map(Pending::pendingQty).toArray(BigDecimal[]::new);
        List<Share> shares = new ArrayList<>();
        for (Received r : received) {
            BigDecimal remaining = r.qty();
            for (int i = 0; i < pending.size() && remaining.signum() > 0; i++) {
                Pending p = pending.get(i);
                if (!p.itemId().equals(r.itemId()) || left[i].signum() <= 0) {
                    continue;
                }
                BigDecimal take = remaining.min(left[i]);
                shares.add(new Share(r.lineNo(), p.orderId(), p.orderLineId(), take));
                left[i] = left[i].subtract(take);
                remaining = remaining.subtract(take);
            }
        }
        return shares;
    }
}
