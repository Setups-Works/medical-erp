package com.setupsworks.meno.modules.catalog.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may ask the catalog module. Only what exists today: more (findItem, search, itemSnapshot) come
 * with the modules that need them.
 */
public interface CatalogFacade {

    /**
     * True when the signed-in tenant's medicine is flagged discontinued (CAT-28). False for an unknown medicine or
     * another tenant's: the caller's own lookup already reports "not found".
     *
     * <p>Purchase, purchase order and sale MUST refuse a discontinued medicine (error code
     * {@code CATALOG_ITEM_DISCONTINUED}, BACKEND_IMPLEMENTATION.md) once they exist; returns follow a tenant setting that
     * is not defined yet (Prakalya to confirm).
     */
    boolean isDiscontinued(UUID itemId);

    /** The signed-in tenant's medicine, or empty for an unknown id or another tenant's. */
    Optional<ItemRef> findItem(UUID itemId);

    /**
     * Active medicines grouped by their HSN code, with how many use each (GST-11 masters check). HSN order. Medicines
     * without an HSN are not in the list: see {@link #itemsWithoutHsn}.
     */
    List<HsnUse> hsnInUse();

    /** Active medicines that have no HSN code (GST-11), by name; at most {@code limit}. */
    List<ItemRef> itemsWithoutHsn(int limit);

    long countItemsWithoutHsn();

    /** The tenant-recorded retention setting for a drug schedule; null years means it has not been confirmed. */
    Optional<ScheduleRetention> scheduleRetention(String scheduleCode);

    /** Active schedule choices for the signed-in tenant's prescription form. */
    List<ScheduleOption> drugSchedules();

    /**
     * Ids of the active medicines that can replace this one (same composition and dosage form, CAT-09), by name, not
     * discontinued. Empty when the medicine is unknown or has no composition or dosage form. POS uses it when a medicine
     * is out of stock.
     */
    List<UUID> substituteIds(UUID itemId);

    record HsnUse(String hsn, long itemCount) {
    }

    record ScheduleRetention(String scheduleCode, Integer retentionYears, String source) {
    }

    record ScheduleOption(String code, String label) { }

    /** The little other modules need to point at a medicine. */
    record ItemRef(UUID id, String name, boolean active, boolean discontinued) {
    }
}
