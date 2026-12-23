package com.setupsworks.meno.modules.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * What customers paid in on a receipt, for the home dashboard's collection widget. A REVERSED receipt never counts;
 * RECORDED and CLEARED do. Dates are inclusive, on the receipt date, all branches. The caller checks permission.
 */
public interface CustomerReceiptTotals {

    BigDecimal received(UUID tenantId, LocalDate from, LocalDate to);
}
