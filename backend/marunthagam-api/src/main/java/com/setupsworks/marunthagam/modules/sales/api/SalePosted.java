package com.setupsworks.marunthagam.modules.sales.api;

import java.util.UUID;

/** A sales invoice was posted (counter bill or back-office invoice), inside its own transaction. */
public record SalePosted(UUID tenantId, UUID invoiceId) {
}
