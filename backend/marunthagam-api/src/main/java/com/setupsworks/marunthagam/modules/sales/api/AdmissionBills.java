package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only facts of bills a hospital pharmacy puts on an admission (INT-09, INT-14) or dispenses a received prescription with
 * (INT-08). Returns made against a bill are netted off. No permission check: the caller's module does that.
 */
public interface AdmissionBills {

    record Line(UUID itemId, BigDecimal qty) {
    }

    /** {@code returned} is the total of the posted credit notes against the bill. */
    record BillFacts(UUID id, UUID branchId, String docNo, LocalDate docDate, String status, BigDecimal total, BigDecimal returned,
            List<Line> lines) {
    }

    /** The newest bill of that number at the branch, if the tenant has one. */
    Optional<BillFacts> findByNumber(UUID tenantId, UUID branchId, String docNo);

    /** In document date and number order; ids of other tenants are simply absent. */
    List<BillFacts> facts(UUID tenantId, Collection<UUID> invoiceIds);
}
