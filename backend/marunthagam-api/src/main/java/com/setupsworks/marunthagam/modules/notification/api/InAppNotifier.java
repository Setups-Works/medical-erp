package com.setupsworks.marunthagam.modules.notification.api;

import java.util.UUID;

/**
 * Puts a notice in one person's in-app notification centre (NTF-01). The notice joins the caller's transaction, so a
 * rolled-back business document leaves no notice behind. The tenant is the current one ({@code TenantContext}); the
 * person must belong to it. Bad input throws {@link IllegalArgumentException} (a programming error, never user input).
 */
public interface InAppNotifier {

    enum Severity { INFO, WARNING, CRITICAL }

    /**
     * @param kind     upper-case code such as LOW_STOCK (2 to 30 letters and underscores)
     * @param title    1 to 120 characters, no spaces at the ends
     * @param body     optional, 1 to 500 characters
     * @param link     optional in-app path such as /inventory/stock; never another site
     */
    record Notice(String kind, Severity severity, String title, String body, String link) {
    }

    /**
     * Returns the id of the new notification, or null when the person has that alert switched off (themselves or
     * through their roles, ADM-04). Kinds that are not alert rules are always delivered.
     */
    UUID notify(UUID userId, Notice notice);
}
