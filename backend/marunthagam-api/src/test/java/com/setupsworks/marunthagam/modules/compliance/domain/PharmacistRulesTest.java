package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class PharmacistRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

    @Test
    void tidiesText() {
        assertThat(PharmacistRules.tidy("  Test   Pharmacist ")).isEqualTo("Test Pharmacist");
        assertThat(PharmacistRules.tidy("   ")).isNull();
        assertThat(PharmacistRules.tidy(null)).isNull();
    }

    @Test
    void noDateIsNeverMarked() {
        assertThat(PharmacistRules.expiry(null, TODAY, 60)).isNull();
    }

    @Test
    void expiredOnlyAfterTheLastValidDay() {
        assertThat(PharmacistRules.expiry(TODAY.minusDays(1), TODAY, 60)).isEqualTo(PharmacistRules.Expiry.EXPIRED);
        assertThat(PharmacistRules.expiry(TODAY, TODAY, 60)).isEqualTo(PharmacistRules.Expiry.EXPIRING);
    }

    @Test
    void expiringWithinTheWarningWindowOnly() {
        assertThat(PharmacistRules.expiry(TODAY.plusDays(60), TODAY, 60)).isEqualTo(PharmacistRules.Expiry.EXPIRING);
        assertThat(PharmacistRules.expiry(TODAY.plusDays(61), TODAY, 60)).isNull();
        assertThat(PharmacistRules.expiry(TODAY.plusDays(10), TODAY, 5)).isNull();
    }
}
