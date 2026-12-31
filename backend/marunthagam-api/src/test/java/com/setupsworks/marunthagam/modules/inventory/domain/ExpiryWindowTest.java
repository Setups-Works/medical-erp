package com.setupsworks.marunthagam.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The tabs of the Expiry dashboard: only configured windows and the word EXPIRED are accepted. */
class ExpiryWindowTest {

    private static final List<Integer> CONFIGURED = List.of(30, 60, 90);

    @Test
    void emptyMeansTheSmallestConfiguredWindow() {
        assertThat(ExpiryWindow.parse(null, CONFIGURED)).contains(ExpiryWindow.ofDays(30));
        assertThat(ExpiryWindow.parse(" ", CONFIGURED)).contains(ExpiryWindow.ofDays(30));
        assertThat(ExpiryWindow.parse("", List.of(45, 15))).contains(ExpiryWindow.ofDays(15));
    }

    @Test
    void onlyConfiguredWindowsAndExpiredAreAccepted() {
        assertThat(ExpiryWindow.parse("60", CONFIGURED)).contains(ExpiryWindow.ofDays(60));
        assertThat(ExpiryWindow.parse("EXPIRED", CONFIGURED)).contains(ExpiryWindow.alreadyExpired());
        // The list is configuration: another deployment may use other windows, and 30 is then refused.
        assertThat(ExpiryWindow.parse("45", List.of(15, 45))).contains(ExpiryWindow.ofDays(45));
        assertThat(ExpiryWindow.parse("30", List.of(15, 45))).isEmpty();
        for (String bad : new String[] { "45", "0", "-30", "030", "3.0", "abc", "expired", "Expired", " 30", "30 ", "99999" }) {
            assertThat(ExpiryWindow.parse(bad, CONFIGURED)).as(bad).isEmpty();
        }
    }

    @Test
    void keyAndLastDay() {
        assertThat(ExpiryWindow.ofDays(90).key()).isEqualTo("90");
        assertThat(ExpiryWindow.alreadyExpired().key()).isEqualTo("EXPIRED");
        assertThat(ExpiryWindow.ofDays(30).lastDay(LocalDate.of(2026, 12, 5))).isEqualTo(LocalDate.of(2027, 1, 4));
    }
}
