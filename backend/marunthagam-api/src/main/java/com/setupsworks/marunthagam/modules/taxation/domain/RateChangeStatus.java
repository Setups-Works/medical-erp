package com.setupsworks.marunthagam.modules.taxation.domain;

/**
 * What a GST rate change would do to one HSN on the change date (GST-15). Only CHANGE and NEW can be applied.
 */
public enum RateChangeStatus {
    /** The HSN has a rate on the change date; it ends the day before and the new rate starts. */
    CHANGE,
    /** The HSN has no rate on the change date; the new rate is simply added. */
    NEW,
    /** The HSN is already at the new rate (same rate and cess) on the change date. */
    SAME,
    /** The HSN already has a rate starting on or after the change date: change or end that one first. */
    LATER_RATE;

    public boolean applicable() {
        return this == CHANGE || this == NEW;
    }
}
