package com.setupsworks.marunthagam.modules.party.api;

import java.util.List;
import java.util.UUID;

/**
 * Implemented by every module that stores a party id so the Party merge preview can say what a merge will move
 * (modules may not read each other's tables, and {@code party} may not depend on them, so they plug in here).
 */
public interface PartyLinkCounter {

    /** One line per kind of linked record this module holds for the party (zero counts are fine, they are skipped). */
    List<Link> count(UUID tenantId, UUID partyId);

    /**
     * {@code key} is stable (the table name), {@code label} is for people, {@code moves} is false for records that
     * stay on the merged party (bank account, health notes, contacts, addresses, licences).
     */
    record Link(String key, String label, long count, boolean moves) {
    }
}
