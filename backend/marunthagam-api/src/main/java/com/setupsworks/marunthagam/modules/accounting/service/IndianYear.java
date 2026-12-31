package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.LocalDate;
import java.time.Month;

/** The April to March year that TDS, TCS and depreciation are worked out for. */
final class IndianYear {

    private IndianYear() {
    }

    /** The calendar year it starts in. */
    static int of(LocalDate day) {
        return day.getMonthValue() >= Month.APRIL.getValue() ? day.getYear() : day.getYear() - 1;
    }

    static LocalDate start(int year) {
        return LocalDate.of(year, Month.APRIL, 1);
    }

    static LocalDate startOf(LocalDate day) {
        return start(of(day));
    }
}
