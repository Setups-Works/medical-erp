package com.setupsworks.marunthagam.modules.inventory.api;

import java.util.UUID;

/** Goods ordered but not received yet, for the Inventory dashboard. Purchase depends on inventory, so it implements this (no module cycle). */
public interface PendingReceipts {

    /** Lines of issued purchase orders with something still to come, over all branches. */
    long openLines(UUID tenantId);
}
