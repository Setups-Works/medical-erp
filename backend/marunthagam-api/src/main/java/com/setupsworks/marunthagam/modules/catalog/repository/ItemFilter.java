package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.UUID;

/**
 * Which medicines the Medicine list, its export and the bulk update mean. Every value but the tenant may be null for
 * "any"; {@code schedule} is a code, or {@link #NO_SCHEDULE} for "not set yet".
 */
public record ItemFilter(UUID tenantId, String search, UUID manufacturerId, String dosageForm, String schedule,
        Boolean active) {

    public static final String NO_SCHEDULE = "NONE";
}
