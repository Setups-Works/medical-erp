package com.setupsworks.marunthagam.modules.tenancy.api;

/**
 * What the current business sells as (PLT-02): retail, wholesale or both, taken from its active firms. It decides which
 * menus and landing page people get; it is not a permission, and every endpoint still checks its own.
 */
public interface TenantEdition {

    /** RETAIL, WHOLESALE or BOTH: a business with a retail firm and a wholesale firm is BOTH. */
    String code();

    /** Whether something made for {@code edition} (RETAIL or WHOLESALE; null = everyone) belongs to this business. */
    default boolean includes(String edition) {
        String mine = code();
        return edition == null || "BOTH".equals(mine) || edition.equals(mine);
    }
}
