package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The dated outstanding bills a party started with (imported on the data step). Their total is the party's opening
 * balance, so a view that lists them must not count the opening balance a second time. Read-only; the caller checks
 * permission.
 */
public interface OpeningBills {

    record Bill(UUID id, String billNo, LocalDate billDate, LocalDate dueDate, BigDecimal amount) {
    }

    /** Oldest due date first; empty when the party has none (or is not this tenant's). */
    List<Bill> list(UUID tenantId, UUID partyId);
}
