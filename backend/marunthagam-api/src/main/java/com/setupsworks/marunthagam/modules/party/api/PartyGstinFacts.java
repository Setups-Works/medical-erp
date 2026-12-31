package com.setupsworks.marunthagam.modules.party.api;

import java.util.List;
import java.util.UUID;

/**
 * Read-only GSTIN facts of the tenant's active parties for the Invoice validation page (taxation, GST-11). The caller
 * checks them. No permission check: the caller's module does that.
 */
public interface PartyGstinFacts {

    /** Active suppliers, customers and retailers that have a GSTIN, by name; at most {@code limit}. */
    List<PartyGstin> withGstin(UUID tenantId, int limit);

    record PartyGstin(UUID id, String partyType, String code, String name, String gstin, String stateCode) {
    }
}
