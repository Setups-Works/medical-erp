package com.setupsworks.marunthagam.modules.platform.api;

import java.util.UUID;

/**
 * The SEC-06 gate for privileged staff actions, for other modules. Call inside the action's own transaction: with the
 * switches on it refuses without an approved elevation (and a second person's approval for destructive ones).
 */
public interface PrivilegedActions {

    void require(String actionCode, UUID subjectId, String subjectLabel);
}
