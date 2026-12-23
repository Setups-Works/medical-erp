package com.setupsworks.meno.modules.subscription.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** LIC-06: where a license stands on a given day. Pure, so it can be tested without a database. */
public final class LicenseLifecycle {

    public enum State {
        NONE, VALID, EXPIRING, GRACE, EXPIRED
    }

    /** Days before the end at which the license counts as expiring. */
    static final int EXPIRING_DAYS = 30;

    private LicenseLifecycle() {
    }

    public static State state(LocalDate endsOn, int graceDays, LocalDate today) {
        if (endsOn == null) {
            return State.NONE;
        }
        if (today.isAfter(endsOn.plusDays(graceDays))) {
            return State.EXPIRED;
        }
        if (today.isAfter(endsOn)) {
            return State.GRACE;
        }
        return ChronoUnit.DAYS.between(today, endsOn) <= EXPIRING_DAYS ? State.EXPIRING : State.VALID;
    }

    /** The reminder that applies (1, 7, 15 or 30 days), or 0 once it has ended. */
    public static int reminder(long daysLeft) {
        if (daysLeft < 0) {
            return 0;
        }
        return daysLeft <= 1 ? 1 : daysLeft <= 7 ? 7 : daysLeft <= 15 ? 15 : 30;
    }
}
