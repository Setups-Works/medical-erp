package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Read-only: the interest on overdue a party was given (PTY-29), for the report that works the interest out. */
public interface PartyInterestTerms {

    /** {@code basis} is SIMPLE_365, SIMPLE_360 or COMPOUND_MONTHLY. */
    record Terms(BigDecimal ratePct, String basis) {
    }

    /** Empty when the party has none, is unknown, a doctor, or another tenant's. */
    Optional<Terms> find(UUID tenantId, UUID partyId);
}
