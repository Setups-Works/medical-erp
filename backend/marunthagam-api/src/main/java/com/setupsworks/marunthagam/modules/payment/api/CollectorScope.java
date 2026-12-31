package com.setupsworks.marunthagam.modules.payment.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Whom a field collector (MOB-03: {@code payment.collection.record} without {@code payment.customer.manage}) may take money
 * from. Implemented by the module that knows the field staff ({@code fieldsales}), so payment does not depend on it.
 */
public interface CollectorScope {

    record Customer(UUID id, String name, String phone, String route) {
    }

    /** {@code earliestDate}: the oldest receipt date the collector may still enter. */
    record Scope(List<Customer> customers, Set<UUID> branchIds, LocalDate earliestDate) {
    }

    /** No customers and no branches when the login is not set up to collect. No permission check: the caller does it. */
    Scope of(UUID tenantId, UUID userId);
}
