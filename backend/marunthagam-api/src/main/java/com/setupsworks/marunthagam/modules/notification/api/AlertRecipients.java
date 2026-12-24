package com.setupsworks.marunthagam.modules.notification.api;

import java.util.List;
import java.util.UUID;

/**
 * Who to tell: the active people of a business who hold a permission. Implemented by identity (which already depends
 * on this module), so every alert source can find its recipients without depending on identity (ADR-0014: permissions,
 * never role names).
 */
public interface AlertRecipients {

    List<UUID> holdersOf(UUID tenantId, String permission);
}
