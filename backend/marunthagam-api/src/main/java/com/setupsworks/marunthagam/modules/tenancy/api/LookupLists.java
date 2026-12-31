package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.List;

/**
 * Platform option lists ({@code lookup_option}: drug schedules, paper sizes, negative-stock policies…), the same for
 * every tenant. Other modules read them here instead of querying the table, and never copy a list into code (rule 13).
 * A module that needs a new list adds its rows in its own migration.
 */
public interface LookupLists {

    /** Active options of a list, in display order; empty for an unknown list. */
    List<LookupItem> options(String listCode);

    /** Whether {@code code} is an active option of the list (validate a submitted value with this). */
    boolean contains(String listCode, String code);

    record LookupItem(String code, String label) {
    }
}
