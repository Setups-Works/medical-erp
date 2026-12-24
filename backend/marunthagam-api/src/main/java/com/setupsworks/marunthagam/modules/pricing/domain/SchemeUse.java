package com.setupsworks.marunthagam.modules.pricing.domain;

/** Where a free-quantity scheme is used: the closed list of {@code ck_free_qty_scheme_applies_to}, not an option list. */
public enum SchemeUse {
    SALE,
    PURCHASE,
    BOTH;

    /** Two uses clash when either is BOTH or they are the same. */
    public boolean overlaps(SchemeUse other) {
        return this == BOTH || other == BOTH || this == other;
    }
}
