package com.setupsworks.marunthagam.modules.party.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Where a statement may be sent (PTY-13): a party's own phone and primary email, and whether it agreed to WhatsApp
 * messages (the opt-in recorded with its payment-reminder rule). Read-only; the caller checks permission.
 */
public interface PartyContact {

    /** {@code type} is the party type (CUSTOMER, RETAILER, SUPPLIER ...); phone is the 10-digit Indian mobile without +91. */
    record Contact(String type, String name, String phone, String email, boolean whatsappOptIn, boolean merged) {
    }

    /** Empty for an unknown id or another business's party. */
    Optional<Contact> find(UUID tenantId, UUID partyId);
}
