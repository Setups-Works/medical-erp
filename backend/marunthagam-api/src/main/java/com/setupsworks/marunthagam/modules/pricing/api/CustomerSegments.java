package com.setupsworks.marunthagam.modules.pricing.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Customer groups an offer can be limited to. Implemented by {@code crm} (CRM-10). No permission check: the caller checks its own. */
public interface CustomerSegments {

    record SegmentRef(UUID id, String name, boolean active) {
    }

    List<SegmentRef> all(UUID tenantId);

    /** False for an unknown or switched-off segment. */
    boolean contains(UUID tenantId, UUID segmentId, UUID partyId, LocalDate day);
}
