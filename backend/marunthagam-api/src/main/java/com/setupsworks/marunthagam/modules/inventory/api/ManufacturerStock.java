package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What is on hand, expired and near expiry per manufacturer, for the manufacturer-wise report (RPT-20, in reporting). Read-only; the caller checks permission. Values are quantity times the batch's landed
 * cost (else purchase rate, else 0), 4 dp. A batch is expired when its expiry date is before {@code today} and near expiry within {@code nearDays} days after it. Stock of medicines with no manufacturer
 * is the row whose {@code key} is empty. Blocked batches count like any other.
 */
public interface ManufacturerStock {

    record Row(String key, String name, BigDecimal stockQty, BigDecimal stockValue, BigDecimal expiredQty, BigDecimal expiredValue, BigDecimal nearQty, BigDecimal nearValue, long batches) {
    }

    /** Every manufacturer with stock, optionally of one branch. */
    List<Row> rows(UUID tenantId, UUID branchId, LocalDate today, int nearDays);
}
