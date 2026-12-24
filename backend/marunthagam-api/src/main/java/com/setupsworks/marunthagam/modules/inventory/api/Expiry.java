package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Expiry status, CALCULATIONS.md section 18. A batch expires on the last day of its printed month (MM/YYYY). The near-expiry
 * window is a branch setting passed in. Dates are calendar dates, so no time zone or daylight saving is involved.
 */
public final class Expiry {

    private static final Pattern MONTH_YEAR = Pattern.compile("^(0[1-9]|1[0-2])/(\\d{4})$");

    private Expiry() {
    }

    public enum Status { EXPIRED, NEAR_EXPIRY, OK }

    public record Result(LocalDate expiryDate, long daysLeft, Status status) {
    }

    public static Result status(String expiry, LocalDate today, BigDecimal nearExpiryDays) {
        Matcher m = MONTH_YEAR.matcher(expiry);
        if (!m.matches()) {
            throw new IllegalArgumentException("Expiry must be MM/YYYY, got " + expiry);
        }
        LocalDate last = YearMonth.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1))).atEndOfMonth();
        long daysLeft = ChronoUnit.DAYS.between(today, last);
        Status status = daysLeft < 0 ? Status.EXPIRED
                : BigDecimal.valueOf(daysLeft).compareTo(nearExpiryDays) <= 0 ? Status.NEAR_EXPIRY : Status.OK;
        return new Result(last, daysLeft, status);
    }
}
