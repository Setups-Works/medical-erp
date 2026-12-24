package com.setupsworks.marunthagam.modules.party.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The licences held by the business's active parties (suppliers, customers, retailers), for the drug licence register (CMP-05, in compliance). Read-only; no permission check,
 * the caller's module does that. Newest-ending first among the filtered rows is NOT used: the soonest expiry comes first, so what needs renewing is at the top.
 */
public interface PartyLicences {

    record PartyLicence(UUID id, UUID partyId, String partyName, String partyType, String kind, String kindLabel, String form, String number, LocalDate validFrom, LocalDate validTo) {
    }

    record Page(List<PartyLicence> items, long totalItems) {
    }

    /** {@code like} (lower-case, wildcards escaped, may be null) narrows by party name or licence number; {@code endsFrom} / {@code endsTo} (inclusive, may be null) bound the end date. */
    Page page(UUID tenantId, String like, LocalDate endsFrom, LocalDate endsTo, int offset, int limit);
}
