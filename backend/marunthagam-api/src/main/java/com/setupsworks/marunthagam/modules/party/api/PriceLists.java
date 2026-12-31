package com.setupsworks.marunthagam.modules.party.api;

import java.util.List;
import java.util.UUID;

/** The price lists a customer group may default to (PTY-12). Implemented by {@code pricing}. */
public interface PriceLists {

    record PriceListRef(UUID id, String name, boolean active) {
    }

    List<PriceListRef> all(UUID tenantId);
}
