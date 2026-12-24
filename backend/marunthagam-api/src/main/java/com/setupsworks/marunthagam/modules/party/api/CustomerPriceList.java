package com.setupsworks.marunthagam.modules.party.api;

import java.util.Optional;
import java.util.UUID;

/** The default price list of the customer's group (PTY-12). Empty when there is none. */
public interface CustomerPriceList {

    Optional<UUID> priceListOf(UUID tenantId, UUID partyId);
}
