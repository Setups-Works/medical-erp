package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read-only billing exceptions for the exception report (RPT-18). The caller checks permission. */
public interface SalesExceptions {

    enum Kind {
        CANCELLED, BACK_DATED, REPRINTED, BELOW_COST, DISCOUNT_APPROVED, FEFO_OVERRIDE, DRAFT_DISCARDED, NO_STOCK
    }

    /** Dates are the day the exception happened (India), inclusive; every field is optional. */
    record Filter(Kind kind, UUID branchId, LocalDate from, LocalDate to) {
    }

    record Row(Kind kind, Instant at, String userName, String branchName, String docNo, String detail,
            BigDecimal amount) {
    }

    /** How many of one kind one user caused on one day. */
    record DayCount(LocalDate day, String userName, Kind kind, long count) {
    }

    /** Newest first. */
    List<Row> rows(UUID tenantId, Filter filter, int offset, int limit);

    long count(UUID tenantId, Filter filter);

    /** Newest day first. */
    List<DayCount> byUserAndDay(UUID tenantId, Filter filter, int offset, int limit);

    long byUserAndDayCount(UUID tenantId, Filter filter);
}
