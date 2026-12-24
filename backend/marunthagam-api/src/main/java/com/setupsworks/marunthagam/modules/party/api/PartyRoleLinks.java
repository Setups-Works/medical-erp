package com.setupsworks.marunthagam.modules.party.api;

import java.util.Optional;
import java.util.UUID;

/** Read-only: the other half of a business that is both a customer and a supplier (PTY-25). */
public interface PartyRoleLinks {

    /** {@code supplierId} and {@code customerId} are the two records of the same business. */
    record Pair(UUID supplierId, String supplierName, UUID customerId, String customerName) {
    }

    /** The pair a party belongs to, from either side; empty when it is in none. */
    Optional<Pair> pairOf(UUID tenantId, UUID partyId);
}
