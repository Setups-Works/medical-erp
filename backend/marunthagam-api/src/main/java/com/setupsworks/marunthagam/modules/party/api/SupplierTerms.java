package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Read-only credit days and opening balance of one supplier, for the supplier ledger (PTY-06, in reporting). The caller checks permission. */
public interface SupplierTerms {

    /**
     * {@code creditDays} null = not set. {@code openingBalance} / {@code openingSide} (DR or CR) are both null when no
     * opening balance is recorded. CR = the business owes the supplier.
     */
    record Terms(Integer creditDays, BigDecimal openingBalance, String openingSide) {
    }

    /** Empty for a customer, doctor, unknown id or another tenant's id. */
    Optional<Terms> find(UUID tenantId, UUID supplierId);
}
