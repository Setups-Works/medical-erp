package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** The salesman master (DOC-04) for the salesman report (WHS-09, in reporting): who they are, their commission percent and how many customers are assigned to them. Read-only; the caller checks permission. */
public interface SalesmanDirectory {

    /** {@code commissionPercent} is null when none is set. */
    record Salesman(UUID id, String code, String name, boolean active, BigDecimal commissionPercent, long customers) {
    }

    List<Salesman> all(UUID tenantId);
}
