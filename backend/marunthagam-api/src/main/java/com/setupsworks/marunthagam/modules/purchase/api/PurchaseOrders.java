package com.setupsworks.marunthagam.modules.purchase.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Purchase orders for a module that makes them on the signed-in person's behalf (MKT-03). The same rules, permission
 * ({@code purchase.order.manage}), numbers, approval limit and audit as the Purchase orders page.
 */
public interface PurchaseOrders {

    /** Quantity and rate before GST as decimal text. */
    record Line(UUID itemId, String qty, String rate) {
    }

    record Ref(UUID id, String docNo, String status) {
    }

    Ref create(UUID supplierId, UUID branchId, LocalDate expectedDate, String notes, List<Line> lines, UUID key);

    /** The order an earlier {@link #create} with this key made. */
    Optional<Ref> placed(UUID key);

    Ref get(UUID orderId);

    /** Issues a draft; false when it first needs a second person's approval. An issued order stays as it is. */
    boolean issue(UUID orderId);

    /** Cancels it; an already cancelled order stays as it is. */
    void cancel(UUID orderId, String reason);
}
