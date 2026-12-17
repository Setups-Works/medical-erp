package com.setupsworks.meno.modules.party.api;

import java.util.Optional;
import java.util.UUID;

/** Read-only customer lookup for other modules (a held bill names the customer it is held for). */
public interface CustomerLookup {

    /** The tenant's customer or retailer; empty for a supplier, doctor, unknown id or another tenant's id. */
    Optional<CustomerRef> find(UUID tenantId, UUID id);

    /** A retail customer (not a wholesale retailer) of the tenant. */
    boolean isRetail(UUID tenantId, UUID id);

    /** {@code merged}: the customer was merged into another (Party merge, PTY-31); it is inactive and can't be changed. */
    record CustomerRef(UUID id, String name, boolean active, boolean merged) {

        public CustomerRef(UUID id, String name, boolean active) {
            this(id, name, active, false);
        }
    }
}
