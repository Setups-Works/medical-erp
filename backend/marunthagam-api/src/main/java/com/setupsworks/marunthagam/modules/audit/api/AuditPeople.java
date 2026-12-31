package com.setupsworks.marunthagam.modules.audit.api;

import java.util.Map;
import java.util.UUID;

/**
 * Names of a tenant's people, for the Audit report. Implemented by identity (which owns the people), so audit never
 * depends on identity: identity depends on {@code audit::api} to record, and plugs this in.
 */
public interface AuditPeople {

    /** Every person of the tenant (active or not), id to full name. A pharmacy has tens, never thousands. */
    Map<UUID, String> names(UUID tenantId);
}
