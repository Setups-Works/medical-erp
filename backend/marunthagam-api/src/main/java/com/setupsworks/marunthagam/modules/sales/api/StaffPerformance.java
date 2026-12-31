package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Sales, discounts, returns and cancellations per person, salesman or outlet for the staff performance report (ANX-08, in reporting). Posted bills by their date, bills cancelled in the period (by the
 * date they were cancelled, credited to whoever made the bill), posted sales returns by their date and the person who wrote them. A salesman is the one set on the customer's sales setup. Read-only; the
 * caller checks permission. {@code key} is empty for "none recorded".
 */
public interface StaffPerformance {

    enum By { USER, SALESMAN, BRANCH }

    /** {@code taxable} and {@code returnedTaxable} are the bills' and returns' value before GST. {@code gross} is the bills' value before discounts, {@code sales} their grand total, {@code discount} the line and bill discounts given. */
    record Row(String key, String name, long bills, BigDecimal gross, BigDecimal sales, BigDecimal discount, long returns, BigDecimal returned, long cancelled, BigDecimal cancelledValue, BigDecimal taxable, BigDecimal returnedTaxable) {
    }

    List<Row> rows(UUID tenantId, By by, UUID branchId, LocalDate from, LocalDate to);
}
