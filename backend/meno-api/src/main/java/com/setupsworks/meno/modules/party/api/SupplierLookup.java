package com.setupsworks.meno.modules.party.api;

import java.util.Optional;
import java.util.UUID;

/** Read-only supplier lookup for other modules (reporting checks a supplier exists before it reports on it). */
public interface SupplierLookup {

    /** The tenant's supplier; empty for a customer, doctor, unknown id or another tenant's id. */
    Optional<SupplierRef> find(UUID tenantId, UUID id);

    record SupplierRef(UUID id, String code, String name, String gstin, boolean active) {
    }
}
