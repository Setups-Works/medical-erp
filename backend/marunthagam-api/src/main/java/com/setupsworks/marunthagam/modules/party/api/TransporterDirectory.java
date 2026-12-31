package com.setupsworks.marunthagam.modules.party.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Read-only view of the tenant's transporter master, for the party's default transporter (PTY-26). It lives here and is
 * implemented by {@code sales} (which owns the {@code transporter} table) because {@code sales} already depends on
 * {@code party::api}: the other direction would be a module cycle. No permission check; the caller's module does that.
 */
public interface TransporterDirectory {

    record TransporterRef(UUID id, String name, boolean active) {
    }

    /** The transporter of this tenant, active or not; empty when unknown or another tenant's. */
    Optional<TransporterRef> find(UUID tenantId, UUID id);
}
