package com.setupsworks.marunthagam.modules.accounting.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** What the expense entries of a period add up to, reversed ones left out. The caller checks permission. */
public interface ExpenseTotals {

    BigDecimal expenses(UUID tenantId, LocalDate from, LocalDate to);
}
