package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Delivery shifts (DLV-03), also those that run past midnight. */
class ShiftClockTest {

    private static final List<Integer> WEDNESDAY = List.of(3);

    private static boolean runs(String from, String to, String now) {
        return ShiftClock.runs(LocalTime.parse(from), LocalTime.parse(to), WEDNESDAY, ZonedDateTime.parse(now + ":00+05:30[Asia/Kolkata]"));
    }

    @Test
    void runsOnItsDayOnly() {
        assertThat(runs("09:00", "18:00", "2026-12-23T09:00")).isTrue();
        assertThat(runs("09:00", "18:00", "2026-12-23T18:00")).isFalse();
        assertThat(runs("09:00", "18:00", "2026-12-24T10:00")).isFalse();
    }

    @Test
    void aNightShiftBelongsToTheDayItStarts() {
        assertThat(runs("20:00", "02:00", "2026-12-23T23:00")).isTrue();
        assertThat(runs("20:00", "02:00", "2026-12-24T01:59")).isTrue();
        assertThat(runs("20:00", "02:00", "2026-12-23T01:00")).isFalse();
    }
}
