package com.setupsworks.marunthagam.modules.subscription.api;

/**
 * What the current business's plan allows (PLT-14, LIC-05). A business with no subscription has no limits yet; a plan
 * field left empty means no limit for that item. Other modules call this before they add a user or a branch.
 */
public interface EntitlementGuard {

    /** What a plan can cap. Bills a month only warns: a counter never refuses a sale (R-38). */
    enum Capacity {
        USERS, BRANCHES, DEVICES
    }

    /**
     * Throws 409 SUBSCRIPTION_LIMIT_REACHED when adding one more would pass the plan's limit. {@code current} is how
     * many the business has now (including ones already promised, such as open invitations).
     */
    void requireRoomForOneMore(Capacity capacity, long current);

    /** LIC-06: 403 SUBSCRIPTION_LICENSE_EXPIRED when a document made on {@code madeOn} is after the grace days. */
    void requireWritableOn(java.time.LocalDate madeOn);

    /** 403 SUBSCRIPTION_LICENSE_EDITION when the plan is for the other edition ({@code RETAIL} or {@code WHOLESALE}). */
    void requireEdition(String edition);

    /** 403 SUBSCRIPTION_LICENSE_FEATURE when the plan does not list {@code feature}. */
    void requireFeature(String feature);
}
