package com.setupsworks.marunthagam.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.subscription.domain.LicenseRenewal;

import org.junit.jupiter.api.Test;

class LicenseRenewalTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 10);
    private static final LocalDate OLD_END = LocalDate.of(2027, 1, 31);

    @Test
    void aRenewalStartsTheDayAfterTheOldOneEnds() {
        var term = LicenseRenewal.term(true, OLD_END, TODAY, TODAY.plusDays(364), TODAY);
        assertThat(term.startsOn()).isEqualTo(OLD_END.plusDays(1));
        assertThat(term.endsOn()).isEqualTo(OLD_END.plusDays(365));
    }

    @Test
    void anUpgradeStartsOnItsOwnDate() {
        assertThat(LicenseRenewal.term(false, OLD_END, TODAY, TODAY.plusDays(364), TODAY).startsOn()).isEqualTo(TODAY);
    }

    @Test
    void creditIsTheUnusedShareOfTheOldTerm() {
        var start = LocalDate.of(2027, 1, 1);
        assertThat(LicenseRenewal.proRataCredit(new BigDecimal("3100"), start, OLD_END, LocalDate.of(2027, 1, 22)))
                .isEqualByComparingTo("1000.00");
        assertThat(LicenseRenewal.proRataCredit(new BigDecimal("3100"), start, OLD_END, OLD_END.plusDays(1)))
                .isEqualByComparingTo("0");
    }
}
