package com.setupsworks.marunthagam.modules.sales.domain;

/**
 * How a target's slabs pay (WHS-22). Businesses do it differently, so it is chosen per target: the highest slab's percent
 * on all the sales, each percent only on the sales inside its own slab, or the highest slab's fixed amount.
 */
public enum IncentiveType {
    PERCENT_ALL, PERCENT_BAND, FIXED
}
