package com.setupsworks.marunthagam.modules.notification.api;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** Which sign-ins still stand, answered by auth (which already depends on this package). For the current tenant. */
public interface LiveSessions {

    /** Those of {@code sessionIds} (refresh-token families) that are neither signed out nor expired. */
    Set<UUID> live(Collection<UUID> sessionIds);
}
