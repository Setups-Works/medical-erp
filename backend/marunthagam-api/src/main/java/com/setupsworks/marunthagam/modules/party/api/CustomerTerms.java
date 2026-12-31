package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Read-only facts of one customer or retailer for the customer ledger (PTY-06, in reporting). The caller checks permission. */
public interface CustomerTerms {

    /**
     * {@code type} is CUSTOMER or RETAILER. {@code openingBalance} / {@code openingSide} (DR or CR) are both null when no
     * opening balance is recorded; DR = the customer owes the business. {@code mergedIntoId} / {@code mergedIntoName}
     * are set when Party merge (PTY-31) retired this customer. {@code creditDays} is the customer's credit period: their own, else
     * their customer group's (null = none), used for the due date of an invoice in the outstanding view.
     */
    record Terms(String name, String gstin, String type, BigDecimal openingBalance, String openingSide,
            UUID mergedIntoId, String mergedIntoName, Integer creditDays) {
    }

    /** Empty for a supplier, doctor, unknown id or another tenant's id. */
    Optional<Terms> find(UUID tenantId, UUID customerId);
}
