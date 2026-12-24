package com.setupsworks.marunthagam.modules.returns.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What was given back to customers on POSTED sales credit notes, for net sales on the home dashboard. Drafts and
 * cancelled notes never count. Dates are inclusive, on the note date, all branches. The caller checks permission.
 */
public interface CreditNoteTotals {

    BigDecimal salesReturns(UUID tenantId, LocalDate from, LocalDate to);
}
