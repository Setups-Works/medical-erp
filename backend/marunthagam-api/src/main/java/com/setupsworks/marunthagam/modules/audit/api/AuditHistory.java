package com.setupsworks.marunthagam.modules.audit.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Recent audit entries of one record, for a page that shows "history" (for example Medicine details). The caller
 * checks its own permission first: this does not, so it must never be exposed on an endpoint as it is. Tenant from the
 * token only.
 */
public interface AuditHistory {

    /** One entry; {@code userName} is null for system work. {@code before} / {@code after} are already masked. */
    record Entry(UUID id, Instant at, String userName, String action, String actionLabel, String summary,
            Map<String, Object> before, Map<String, Object> after) {
    }

    /** The newest {@code limit} entries of the record, newest first. */
    List<Entry> recent(AuditEntity entity, UUID entityId, int limit);
}
