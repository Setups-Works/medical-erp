package com.setupsworks.marunthagam.modules.tenancy.domain;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

/** Opening hours of a shop (OMN-01): Indian wall-clock spells by weekday, 1 Monday to 7 Sunday. */
public final class OpeningHours {

    /** {@code closes} at or before {@code opens} runs into the next day; the same time is 24 hours. */
    public record Spell(int day, LocalTime opens, LocalTime closes) {

        boolean pastMidnight() {
            return !closes.isAfter(opens);
        }
    }

    private OpeningHours() {
    }

    /** True when two spells of one day run into each other, or a day's last one runs into the next day's first. */
    public static boolean overlap(List<Spell> spells) {
        for (Spell a : spells) {
            for (Spell b : spells) {
                if (a == b) {
                    continue;
                }
                boolean sameDay = a.day() == b.day() && !b.opens().isBefore(a.opens())
                        && (a.pastMidnight() || b.opens().isBefore(a.closes()));
                boolean nextDay = b.day() == a.day() % 7 + 1 && a.pastMidnight() && b.opens().isBefore(a.closes());
                if (sameDay || nextDay) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean openAt(List<Spell> spells, ZonedDateTime now) {
        LocalTime t = now.toLocalTime();
        int today = now.getDayOfWeek().getValue();
        int yesterday = today == 1 ? 7 : today - 1;
        return spells.stream().anyMatch(s -> s.day() == today && !t.isBefore(s.opens()) && (s.pastMidnight() || t.isBefore(s.closes()))
                || s.day() == yesterday && s.pastMidnight() && t.isBefore(s.closes()));
    }
}
