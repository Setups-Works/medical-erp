package com.setupsworks.marunthagam.modules.tenancy.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

import com.setupsworks.marunthagam.modules.tenancy.domain.OpeningHours.Spell;

import org.junit.jupiter.api.Test;

/** Opening hours (OMN-01). 23 December 2026 is a Wednesday (3). */
class OpeningHoursTest {

    private static Spell spell(int day, String opens, String closes) {
        return new Spell(day, LocalTime.parse(opens), LocalTime.parse(closes));
    }

    private static boolean open(String at, Spell... spells) {
        return OpeningHours.openAt(List.of(spells), ZonedDateTime.parse(at + ":00+05:30[Asia/Kolkata]"));
    }

    @Test
    void closesForLunch() {
        Spell[] day = { spell(3, "09:00", "13:00"), spell(3, "17:00", "21:00") };
        assertThat(open("2026-12-23T12:59", day)).isTrue();
        assertThat(open("2026-12-23T13:00", day)).isFalse();
        assertThat(open("2026-12-23T17:00", day)).isTrue();
        assertThat(OpeningHours.overlap(List.of(day))).isFalse();
    }

    @Test
    void runsPastMidnightAndAllDay() {
        assertThat(open("2026-12-24T00:30", spell(3, "18:00", "01:00"))).isTrue();
        assertThat(open("2026-12-23T00:30", spell(3, "18:00", "01:00"))).isFalse();
        assertThat(open("2026-12-23T23:59", spell(3, "00:00", "00:00"))).isTrue();
        assertThat(open("2026-12-24T00:00", spell(3, "00:00", "00:00"))).isFalse();
    }

    @Test
    void findsSpellsThatRunIntoEachOther() {
        assertThat(OpeningHours.overlap(List.of(spell(3, "09:00", "14:00"), spell(3, "13:00", "21:00")))).isTrue();
        assertThat(OpeningHours.overlap(List.of(spell(7, "18:00", "02:00"), spell(1, "01:00", "05:00")))).isTrue();
        assertThat(OpeningHours.overlap(List.of(spell(3, "00:00", "00:00"), spell(4, "00:00", "00:00")))).isFalse();
    }
}
