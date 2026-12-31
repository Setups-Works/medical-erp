package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionGateRules.Given;

import org.junit.jupiter.api.Test;

/** The prescription gate's rules (POS-06): found, same branch, not linked elsewhere, and age only when switched on. */
class PrescriptionGateRulesTest {

    private static final UUID BRANCH = UUID.randomUUID();
    private static final UUID INVOICE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);

    private static Given rx(UUID branch, UUID linked, LocalDate date) {
        return new Given(branch, linked, date);
    }

    @Test
    void aMissingPrescriptionIsNotFound() {
        assertThat(PrescriptionGateRules.problem(null, BRANCH, INVOICE, null, TODAY)).isEqualTo(PrescriptionGateRules.NOT_FOUND);
    }

    @Test
    void anotherBranchIsRefused() {
        assertThat(PrescriptionGateRules.problem(rx(UUID.randomUUID(), null, TODAY), BRANCH, INVOICE, null, TODAY))
                .isEqualTo(PrescriptionGateRules.BRANCH_MISMATCH);
    }

    @Test
    void linkedToAnotherSaleIsRefusedButTheSameSaleIsFine() {
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, UUID.randomUUID(), TODAY), BRANCH, INVOICE, null, TODAY))
                .isEqualTo(PrescriptionGateRules.LINKED_ELSEWHERE);
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, INVOICE, TODAY), BRANCH, INVOICE, null, TODAY)).isNull();
        // A bill not posted yet (no invoice id) cannot reuse a prescription that is already linked.
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, INVOICE, TODAY), BRANCH, null, null, TODAY))
                .isEqualTo(PrescriptionGateRules.LINKED_ELSEWHERE);
    }

    @Test
    void ageIsIgnoredWhileTheValiditySettingIsOff() {
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, null, TODAY.minusDays(4000)), BRANCH, INVOICE, null, TODAY)).isNull();
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, null, null), BRANCH, INVOICE, null, TODAY)).isNull();
    }

    @Test
    void whenOnTheLastValidDayPassesAndTheNextDayExpires() {
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, null, TODAY.minusDays(180)), BRANCH, INVOICE, 180, TODAY)).isNull();
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, null, TODAY.minusDays(181)), BRANCH, INVOICE, 180, TODAY))
                .isEqualTo(PrescriptionGateRules.EXPIRED);
    }

    @Test
    void whenOnAnUndatedOrFutureDatedPrescription() {
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, null, null), BRANCH, INVOICE, 180, TODAY))
                .isEqualTo(PrescriptionGateRules.DATE_MISSING);
        assertThat(PrescriptionGateRules.problem(rx(BRANCH, null, TODAY.plusDays(2)), BRANCH, INVOICE, 180, TODAY)).isNull();
    }

    @Test
    void everyCodeHasAFriendlyMessage() {
        for (String code : new String[] { PrescriptionGateRules.REQUIRED, PrescriptionGateRules.NOT_FOUND,
                PrescriptionGateRules.BRANCH_MISMATCH, PrescriptionGateRules.LINKED_ELSEWHERE,
                PrescriptionGateRules.DATE_MISSING, PrescriptionGateRules.EXPIRED }) {
            assertThat(PrescriptionGateRules.message(code, 30)).isNotBlank().doesNotContain("COMPLIANCE_");
        }
        assertThat(PrescriptionGateRules.message(PrescriptionGateRules.EXPIRED, 30)).contains("30 days");
    }
}
