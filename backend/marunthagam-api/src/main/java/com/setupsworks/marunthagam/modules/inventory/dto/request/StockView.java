package com.setupsworks.marunthagam.modules.inventory.dto.request;

/** The filter tabs of the stock overview. A closed list of the screen, not a business option list. */
public enum StockView {
    /** Every medicine that has a batch, even with nothing on hand. */
    ALL,
    /** On hand above 0. */
    IN_STOCK,
    /** At least one batch with stock that is inside the near-expiry window (and not yet expired). */
    NEAR_EXPIRY,
    /** At least one batch with stock that is past its expiry date. */
    EXPIRED
}
