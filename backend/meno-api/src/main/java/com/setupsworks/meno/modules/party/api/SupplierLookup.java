package com.setupsworks.meno.modules.party.api;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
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
    /** Names of the tenant's suppliers among {@code ids} (an id that is not a supplier of the tenant is left out). */
    default Map<UUID, String> names(UUID tenantId, Collection<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        for (UUID id : ids) {
            find(tenantId, id).ifPresent(s -> names.put(id, s.name()));
        return names;
    }
    record SupplierRef(UUID id, String code, String name, String gstin, boolean active) {
    }
}
