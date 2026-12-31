package com.setupsworks.marunthagam.modules.pricing.domain;

/** Where a scheme stands today: a list filter and a label of the screen, not a business option list. */
public enum SchemeState {
    /** Active and today is inside its dates. */
    CURRENT,
    /** Active and starts after today. */
    UPCOMING,
    /** Active but its last day is before today. */
    ENDED,
    /** Switched off. */
    OFF
}
