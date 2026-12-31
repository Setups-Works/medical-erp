package com.setupsworks.marunthagam.modules.subscription.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** LIC-06: where a license stands on a given day. Pure, so it can be tested without a database. */
public final class LicenseLifecycle {

    public enum State {
        NONE, VALID, EXPIRING, GRACE, EXPIRED
    }

    private LicenseLifecycle() {
    }

    public static State state(LocalDate endsOn, int graceDays, LocalDate today, int expiringDays) {
        if (endsOn == null) {
            return State.NONE;
        }
        if (today.isAfter(endsOn.plusDays(graceDays))) {
            return State.EXPIRED;
        }
        if (today.isAfter(endsOn)) {
            return State.GRACE;
        }
        return ChronoUnit.DAYS.between(today, endsOn) <= expiringDays ? State.EXPIRING : State.VALID;
    }

    /** The tightest reminder that applies (the smallest configured day at or above what is left), or 0 once ended. */
    public static int reminder(long daysLeft, java.util.List<Integer> reminderDays) {
        if (daysLeft < 0) {
            return 0;
        }
        return reminderDays.stream().mapToInt(Integer::intValue).filter(d -> daysLeft <= d).min()
                .orElseGet(() -> reminderDays.stream().mapToInt(Integer::intValue).max().orElse(0));
    }
}
