package com.setupsworks.marunthagam.modules.catalog.api;

import java.util.Collection;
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

    /** The manufacturer of the signed-in tenant's medicine; empty when the medicine is unknown or has none (PRC-11 company-wise discounts). */
    Optional<UUID> manufacturerOf(UUID itemId);

    /** The name of the signed-in tenant's manufacturer, or empty for an unknown id or another tenant's. */
    Optional<String> manufacturerName(UUID manufacturerId);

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

    /**
     * Every active schedule with what the pharmacy recorded for it (all null = not confirmed yet), in list order. The
     * restricted-medicine alerts read their rules here.
     */
    List<ScheduleRule> scheduleRules();

    /** The platform list's "no schedule" code: a medicine under it is restricted only when its own rx flag says so. */
    String UNSCHEDULED_CODE = "OTC";

    /**
     * Active medicines that are restricted (a schedule other than {@link #UNSCHEDULED_CODE}, or the prescription flag
     * on), by schedule then name. {@code q} is a lower-case text over name, generic name and code; {@code onlyItemIds}
     * (null = no limit) keeps those medicines only.
     */
    RestrictedItemPage restrictedItems(String q, String scheduleCode, Collection<UUID> onlyItemIds, int offset, int limit);

    /** How many restricted medicines there are for each schedule and prescription flag (whole list, no filter). */
    List<RestrictedGroup> restrictedGroups();

    /** How many of these medicines are restricted. */
    long countRestrictedAmong(Collection<UUID> itemIds);

    /** A medicine of the signed-in tenant with its classification, restricted or not; empty if unknown or another tenant's. */
    Optional<RestrictedItem> classifiedItem(UUID itemId);

    /** {@link #classifiedItem} for many medicines in one read. */
    java.util.List<RestrictedItem> classifiedItems(java.util.Collection<UUID> itemIds);

    record ScheduleRule(String code, String label, Boolean rxRequired, Boolean registerRequired, Integer retentionYears,
            String source) {
    }

    record RestrictedItem(UUID id, String name, String genericName, String dosageForm, String packLabel,
            String scheduleCode, Boolean rxRequired, boolean restricted) {
    }

    record RestrictedItemPage(List<RestrictedItem> items, long total) {
    }

    record RestrictedGroup(String scheduleCode, Boolean rxRequired, long itemCount) {
    }

    record HsnUse(String hsn, long itemCount) {
    }

    record ScheduleRetention(String scheduleCode, Integer retentionYears, String source) {
    }

    record ScheduleOption(String code, String label) { }

    /** The little other modules need to point at a medicine. */
    record ItemRef(UUID id, String name, boolean active, boolean discontinued) {
    }
}
