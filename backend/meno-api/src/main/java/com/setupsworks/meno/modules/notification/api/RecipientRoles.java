package com.setupsworks.meno.modules.notification.api;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What the notification module needs to know about roles, answered by identity (which already depends on this
 * package, so the dependency points this way round). Both calls are for the current tenant.
 */
public interface RecipientRoles {

    record Role(String code, String label) {
    }

    /** The business's live roles, defaults and its own, in display order. */
    List<Role> roles();

    /** The role codes one person of this business holds; empty for an unknown person. */
    Set<String> rolesOf(UUID userId);
}
