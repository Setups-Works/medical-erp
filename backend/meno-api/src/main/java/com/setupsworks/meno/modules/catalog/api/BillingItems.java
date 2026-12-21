package com.setupsworks.meno.modules.catalog.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** What the billing counter needs to know about a medicine (POS-02, POS-22, POS-28). Active medicines only. */
public interface BillingItems {

    record Item(UUID id, String code, String name, String genericName, String composition, String manufacturerName,
            String packLabel, BigDecimal unitsPerPack, String hsnCode, String schedule, boolean discontinued,
            boolean barcodeMatch) {
    }

    /** Exact barcode or code first; matches name, brand, generic name, composition (salts), code and manufacturer. */
    List<Item> search(UUID tenantId, String text, int limit);

    List<Item> find(UUID tenantId, Collection<UUID> itemIds);
}
