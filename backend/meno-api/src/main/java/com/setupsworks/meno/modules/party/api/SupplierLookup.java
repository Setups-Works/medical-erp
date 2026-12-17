package com.setupsworks.meno.modules.party.api;

import java.util.Optional;
import java.util.UUID;

/** Read-only supplier lookup for other modules (reporting checks a supplier exists before it reports on it). */
public interface SupplierLookup {

    /** The tenant's supplier; empty for a customer, doctor, unknown id or another tenant's id. */
    Optional<SupplierRef> find(UUID tenantId, UUID id);

    /** {@code merged}: the supplier was merged into another (Party merge, PTY-31); it is inactive and can't be changed. */
    record SupplierRef(UUID id, String code, String name, String gstin, boolean active, boolean merged) {

        public SupplierRef(UUID id, String code, String name, String gstin, boolean active) {
            this(id, code, name, gstin, active, false);
        }
    }
}
