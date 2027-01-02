package com.setupsworks.marunthagam.modules.purchase.domain;

/** The text form of an agreed rate (PTY-11): the purchase rate before GST. */
public final class SupplierRateRules {

    /** Up to 10 whole digits and 4 decimals; leading zeros only for 0.x (matches the column and its CHECK). */
    public static final String RATE_PATTERN = "^(0|[1-9][0-9]{0,9})(\\.[0-9]{1,4})?$";
    public static final String RATE_MESSAGE = "Enter a rate above 0, with up to 4 decimals.";

    private SupplierRateRules() {
    }
}
