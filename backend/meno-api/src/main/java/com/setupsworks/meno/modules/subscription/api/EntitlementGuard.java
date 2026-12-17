package com.setupsworks.meno.modules.subscription.api;

/**
 * What the current business's plan allows (PLT-14, LIC-05). A business with no subscription has no limits yet; a plan
 * field left empty means no limit for that item. Other modules call this before they add a user or a branch.
 */
public interface EntitlementGuard {

    /** What a plan can cap. Devices and bills a month wait for their rules (LICENSING.md, not confirmed). */
    enum Capacity {
        USERS, BRANCHES
    }

    /**
     * Throws 409 SUBSCRIPTION_LIMIT_REACHED when adding one more would pass the plan's limit. {@code current} is how
     * many the business has now (including ones already promised, such as open invitations).
     */
    void requireRoomForOneMore(Capacity capacity, long current);
}
