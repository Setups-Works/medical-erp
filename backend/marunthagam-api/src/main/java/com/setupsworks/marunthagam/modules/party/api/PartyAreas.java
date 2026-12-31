package com.setupsworks.marunthagam.modules.party.api;

import java.util.Map;
import java.util.UUID;

/** The city of each party's address, for area-wise reports. The caller checks permission. */
public interface PartyAreas {

    /** By party id; a party with no address is absent. With several addresses the first recorded one counts. */
    Map<UUID, String> cities(UUID tenantId);
}
