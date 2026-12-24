package com.setupsworks.marunthagam.modules.audit.api;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Audit entries of chosen record types in a period, for an inspection pack. Summaries only, no before / after values.
 * The caller checks its own permission first. Tenant from the token only.
 */
public interface AuditTrail {

    record Line(Instant at, String userName, String action, String entity, String summary) {
    }

    /** Newest first, at most {@code limit}. */
    List<Line> between(Set<AuditEntity> entities, Instant from, Instant to, int limit);
}
