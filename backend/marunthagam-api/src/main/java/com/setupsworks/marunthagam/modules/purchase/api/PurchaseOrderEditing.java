package com.setupsworks.marunthagam.modules.purchase.api;

import java.util.UUID;

/**
 * A draft purchase order is about to be changed, inside the changing transaction. A listener that holds its own copy of
 * the order (an online order to a distributor) refuses by throwing.
 */
public record PurchaseOrderEditing(UUID tenantId, UUID orderId) {
}
