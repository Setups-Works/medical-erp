package com.setupsworks.marunthagam.modules.catalog.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Finds which of a business's own medicines another business's medicine is, or adds it (MKT-03). */
public interface ItemMatching {

    /** A medicine as another business describes it. {@code barcodes} leaves out that business's own printed labels. */
    record Foreign(String name, String genericName, String composition, String manufacturerName, String packLabel,
            String hsnCode, List<String> barcodes) {
    }

    /** {@code by}: BARCODE or NAME. */
    record Match(UUID itemId, String by) {
    }

    /** By barcode first, then the same name, pack and manufacturer. Empty when nothing or more than one fits. */
    Optional<Match> match(UUID tenantId, Foreign item);

    /** The manufacturers' barcodes of each medicine (own INTERNAL labels left out). */
    Map<UUID, List<String>> barcodes(UUID tenantId, Collection<UUID> itemIds);

    /**
     * Adds it to the signed-in business as a new medicine (needs {@code catalog.item.manage}). The schedule and Rx stay
     * empty until a pharmacist confirms them, as with an import.
     */
    UUID add(Foreign item);
}
