package com.setupsworks.marunthagam.modules.notification.api;

import java.util.Optional;
import java.util.UUID;

/** The name a business signs its messages with. Implemented by {@code tenancy}, which depends on this module. */
public interface BusinessName {

    Optional<String> of(UUID tenantId);
}
