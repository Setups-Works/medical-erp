package com.setupsworks.marunthagam.modules.subscription.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** LIC-06 states and reminder days. */
class LicenseLifecycleTest {

    private static final LocalDate END = LocalDate.of(2027, 3, 31);

    @Test
    void movesThroughTheStates() {
        assertThat(LicenseLifecycle.state(END, 7, END.minusDays(31), 30)).isEqualTo(LicenseLifecycle.State.VALID);
        assertThat(LicenseLifecycle.state(END, 7, END, 30)).isEqualTo(LicenseLifecycle.State.EXPIRING);
        assertThat(LicenseLifecycle.state(END, 7, END.plusDays(7), 30)).isEqualTo(LicenseLifecycle.State.GRACE);
        assertThat(LicenseLifecycle.state(END, 7, END.plusDays(8), 30)).isEqualTo(LicenseLifecycle.State.EXPIRED);
        assertThat(LicenseLifecycle.reminder(15, java.util.List.of(30, 15, 7, 1))).isEqualTo(15);
        assertThat(LicenseLifecycle.reminder(1, java.util.List.of(30, 15, 7, 1))).isEqualTo(1);
    }
}
