package com.setupsworks.marunthagam.modules.party.api;

import java.util.List;
import java.util.UUID;

/** Every supplier, customer and retailer of a business that has not been merged away. The caller checks permission. */
public interface PartyDirectory {

    record PartyName(UUID id, boolean supplier, String code, String name) {
    }

    List<PartyName> all(UUID tenantId);
}
