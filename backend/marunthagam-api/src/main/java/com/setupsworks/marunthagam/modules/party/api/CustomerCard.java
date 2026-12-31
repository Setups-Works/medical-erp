package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only header facts of one retail customer for the customer history page (CRM-01, in reporting): identity, phone,
 * group and credit terms. The caller checks permission ({@code party.customer.view}, the same one the customer details
 * screen needs, so nothing is shown here that screen does not show).
 */
public interface CustomerCard {

    /** {@code creditDays} / {@code creditLimit} are null when none is recorded. {@code mergedIntoId} is set when Party merge retired the customer. */
    record Card(String code, String name, String phone, String groupName, Integer creditDays, BigDecimal creditLimit,
            boolean active, UUID mergedIntoId, String mergedIntoName) {
    }

    /** Empty for a retailer, supplier, doctor, unknown id or another tenant's id: the history is for retail customers only. */
    Optional<Card> find(UUID tenantId, UUID customerId);
}
