package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.LocalDate;

/** The days a book covers. */
record BooksPeriod(LocalDate from, LocalDate to) {

    private static final int MAX_DAYS = 3660;

    /** From defaults to the first of the month of To, To to today; From not after To. */
    static BooksPeriod of(LocalDate from, LocalDate to, LocalDate today) {
        LocalDate end = to == null ? today : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw AccountingErrors.invalid("ACCOUNTING_RANGE_INVALID", "The From date must be on or before the To date.",
                    "from");
        }
        return new BooksPeriod(start, end);
    }

    /** At most ten years. */
    static BooksPeriod upToTenYears(LocalDate from, LocalDate to, LocalDate today) {
        BooksPeriod period = of(from, to, today);
        if (period.from.plusDays(MAX_DAYS).isBefore(period.to)) {
            throw AccountingErrors.invalid("ACCOUNTING_RANGE_INVALID", "Choose a period of up to ten years.", "to");
        }
        return period;
    }
}
