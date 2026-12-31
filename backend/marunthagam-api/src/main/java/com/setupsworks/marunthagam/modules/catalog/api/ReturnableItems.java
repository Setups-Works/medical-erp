package com.setupsworks.marunthagam.modules.catalog.api;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** What decides whether a medicine may come back over the counter without its bill (RET-09). */
public interface ReturnableItems {

    /** {@code schedule} is null while nobody has said which schedule the medicine is in. */
    record Facts(UUID itemId, String schedule, boolean prescription, boolean coldChain) {
    }

    /** The tenant's medicines among these ids; unknown ids and another tenant's are left out. */
    List<Facts> find(UUID tenantId, Collection<UUID> itemIds);
}
