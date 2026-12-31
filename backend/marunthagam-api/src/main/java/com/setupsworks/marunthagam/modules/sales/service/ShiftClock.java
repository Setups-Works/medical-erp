package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryShift;

/** Is a delivery shift running now? Shifts are Indian wall-clock times; one may run past midnight. */
final class ShiftClock {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private ShiftClock() {
    }

    /** Null when the rider has no shift. */
    static Boolean onShift(DeliveryShift shift, Clock clock) {
        return shift == null ? null
                : runs(shift.getStartsAt(), shift.getEndsAt(), shift.getDays(), ZonedDateTime.now(clock.withZone(ZONE)));
    }

    static boolean runs(LocalTime from, LocalTime to, List<Integer> days, ZonedDateTime now) {
        LocalTime t = now.toLocalTime();
        int today = now.getDayOfWeek().getValue();
        if (from.isBefore(to)) {
            return days.contains(today) && !t.isBefore(from) && t.isBefore(to);
        }
        int yesterday = today == 1 ? 7 : today - 1;
        return days.contains(today) && !t.isBefore(from) || days.contains(yesterday) && t.isBefore(to);
    }
}
