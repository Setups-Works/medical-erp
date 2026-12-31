package com.setupsworks.marunthagam.modules.inventory.api;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The medicines and batches this business has on its banned and recalled list (CAT-12, CMP-06): they may not be sold or
 * bought. Implemented by {@code compliance} (which already depends on inventory, so the dependency points this way). No
 * permission of its own: a cashier who may not open the list still may not sell from it.
 */
public interface ProhibitedStock {

    /** {@code batchNo} null: every batch of the medicine. {@code kind} is BANNED or RECALLED. */
    record Entry(UUID itemId, String itemName, String batchNo, String kind, String referenceNo) {

        public boolean covers(UUID item, String batch) {
            return itemId.equals(item) && (batchNo == null || batch != null && batchNo.equalsIgnoreCase(batch.strip()));
        }

        /** Why it is refused, in the words the counter shows, e.g. "is banned (notice GSR 1(E))". */
        public String reason() {
            String what = "BANNED".equals(kind) ? "is banned" : "is recalled";
            return (batchNo == null ? what : "batch " + batchNo + " " + what) + " (notice " + referenceNo + ")";
        }
    }

    /** The entries in force for any of these medicines, newest notice first; an empty collection reads nothing. */
    List<Entry> active(UUID tenantId, Collection<UUID> itemIds);

    /** The entry that covers this medicine and batch, if any. Without a batch only whole-medicine entries count. */
    static Optional<Entry> covering(List<Entry> entries, UUID itemId, String batchNo) {
        return entries.stream().filter(e -> e.covers(itemId, batchNo)).findFirst();
    }
}
