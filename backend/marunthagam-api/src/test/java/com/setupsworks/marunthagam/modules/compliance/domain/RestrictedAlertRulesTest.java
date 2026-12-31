package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.setupsworks.marunthagam.modules.compliance.domain.RestrictedAlertRules.Recorded;
import com.setupsworks.marunthagam.modules.compliance.domain.RestrictedAlertRules.Status;

import org.junit.jupiter.api.Test;

/** Restricted medicine alert rules (CMP-09) with synthetic values only. */
class RestrictedAlertRulesTest {

    @Test
    void nothingRecordedIsNotConfirmedNeverADefault() {
        for (var r : new Recorded[] { null, Recorded.NOTHING }) {
            var w = RestrictedAlertRules.warnings(null, r);
            assertThat(w).extracting(x -> x.key()).containsExactly("PRESCRIPTION_REQUIRED", "REGISTER_REQUIRED", "RETENTION");
            assertThat(w).extracting(x -> x.status()).containsOnly(Status.NOT_CONFIRMED);
            assertThat(RestrictedAlertRules.anyNotConfirmed(w)).isTrue();
        }
        // An item flag of false is not a statement that the schedule needs no prescription.
        assertThat(RestrictedAlertRules.warnings(false, null).get(0).status()).isEqualTo(Status.NOT_CONFIRMED);
    }

    @Test
    void recordedChoicesMapOneToOne() {
        var w = RestrictedAlertRules.warnings(null, new Recorded(true, false, 3));
        assertThat(w.get(0).status()).isEqualTo(Status.REQUIRED);
        assertThat(w.get(1).status()).isEqualTo(Status.NOT_REQUIRED);
        assertThat(w.get(2).status()).isEqualTo(Status.REQUIRED);
        assertThat(w.get(2).years()).isEqualTo(3);
        assertThat(w.get(2).text()).isEqualTo("Keep the records for 3 years.");
        assertThat(RestrictedAlertRules.anyNotConfirmed(w)).isFalse();
    }

    @Test
    void oneYearZeroYearsAndTheMedicinesOwnFlag() {
        assertThat(RestrictedAlertRules.warnings(null, new Recorded(false, true, 1)).get(2).text())
                .isEqualTo("Keep the records for 1 year.");
        assertThat(RestrictedAlertRules.warnings(null, new Recorded(false, true, 0)).get(2).status())
                .isEqualTo(Status.NOT_REQUIRED);
        // The stricter statement wins: the medicine's own flag on beats a rule that says no.
        assertThat(RestrictedAlertRules.warnings(true, new Recorded(false, null, null)).get(0).status())
                .isEqualTo(Status.REQUIRED);
        assertThat(RestrictedAlertRules.warnings(false, new Recorded(false, null, null)).get(0).status())
                .isEqualTo(Status.NOT_REQUIRED);
    }
}
