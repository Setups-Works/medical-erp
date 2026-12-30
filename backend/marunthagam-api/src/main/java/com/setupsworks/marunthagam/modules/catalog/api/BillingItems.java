package com.setupsworks.marunthagam.modules.catalog.api;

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

    /**
     * Names that sound or are spelt like {@code text} (typing mistakes), best first. Only for typed words: never used for
     * a barcode, and the screen makes the person choose, because medicine names can look alike.
     */
    List<Item> searchSimilar(UUID tenantId, String text, int limit);

    List<Item> find(UUID tenantId, Collection<UUID> itemIds);

    /** The barcodes of each of these medicines (lower case); a medicine without one is left out. */
    java.util.Map<UUID, List<String>> barcodes(UUID tenantId, Collection<UUID> itemIds);

    /** The active, not discontinued medicines by name, for a list kept on a phone (MOB-02). */
    List<Item> all(UUID tenantId, int limit);

    /** Active medicines with the same salts, strength and dosage form as {@code itemId} (CAT-09), by name. */
    List<Item> substitutes(UUID tenantId, UUID itemId, int limit);

    /** Both are active medicines of the tenant with the same salts, strength and dosage form. */
    boolean sameMedicine(UUID tenantId, UUID itemId, UUID otherId);

    /** A component of a bundle: the medicine and how many of its packs go into one bundle (CAT-26). */
    record BundlePart(UUID itemId, BigDecimal qty) {
    }

    /** An active bundle / kit whose components are all active, not discontinued medicines. {@code barcodeMatch}: the text was its exact barcode or code. */
    record Bundle(UUID id, String code, String name, boolean barcodeMatch, java.util.List<BundlePart> parts) {
    }

    /** Active bundles matching the name, code or barcode (CAT-26): billing adds one line per component, so stock comes off the components. */
    List<Bundle> searchBundles(UUID tenantId, String text, int limit);

    /** The code of the rack each medicine is kept on at a branch; a medicine without one is absent. */
    java.util.Map<UUID, String> racks(UUID tenantId, UUID branchId, Collection<UUID> itemIds);
}
