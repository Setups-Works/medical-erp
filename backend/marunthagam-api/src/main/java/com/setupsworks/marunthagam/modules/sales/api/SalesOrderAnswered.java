package com.setupsworks.marunthagam.modules.sales.api;

import java.util.UUID;

/** A sales order was confirmed ({@code confirmed}) or cancelled with a reason. Published inside that transaction. */
public record SalesOrderAnswered(UUID tenantId, UUID orderId, boolean confirmed, String reason) {
}
