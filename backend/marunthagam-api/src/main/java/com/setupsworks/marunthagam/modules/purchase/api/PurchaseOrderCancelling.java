package com.setupsworks.marunthagam.modules.purchase.api;

import java.util.UUID;

/** A purchase order is about to be cancelled, in the same transaction. A listener that throws stops it. */
public record PurchaseOrderCancelling(UUID tenantId, UUID orderId) {
}
