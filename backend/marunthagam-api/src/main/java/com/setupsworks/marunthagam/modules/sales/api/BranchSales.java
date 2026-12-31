package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read-only posted sales invoices with their branch, for the branch comparison. No permission check: the caller does it. */
public interface BranchSales {

    /** {@code lines} = the number of medicine lines on the bill, so a bill with stock cost missing on a line shows. */
    record Bill(UUID invoiceId, UUID branchId, BigDecimal total, BigDecimal taxable, int lines) {
    }

    /** POSTED invoices dated between the two dates, both inclusive. */
    List<Bill> posted(UUID tenantId, LocalDate from, LocalDate to);
}
