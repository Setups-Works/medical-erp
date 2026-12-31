package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.junit.jupiter.api.Test;

class ScheduleRegisterRulesTest {

    @Test
    void normalisesCodesAndSearch() {
        assertThat(ScheduleRegisterRules.code(" h1 ")).isEqualTo("H1");
        assertThat(ScheduleRegisterRules.code("  ")).isNull();
        assertThat(ScheduleRegisterRules.search("  para   cetamol ")).isEqualTo("para cetamol");
        assertThat(ScheduleRegisterRules.search(" ")).isNull();
    }

    @Test
    void checksTheDateRange() {
        LocalDate d = LocalDate.of(2026, 12, 1);
        ScheduleRegisterRules.checkRange(null, null, 30);
        ScheduleRegisterRules.checkRange(d, null, 30);
        ScheduleRegisterRules.checkRange(d, d.plusDays(29), 30);
        assertThatThrownBy(() -> ScheduleRegisterRules.checkRange(d, d.minusDays(1), 30))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMPLIANCE_DATE_RANGE_INVALID"));
        assertThatThrownBy(() -> ScheduleRegisterRules.checkRange(d, d.plusDays(30), 30))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.code()).isEqualTo("COMPLIANCE_REGISTER_RANGE_TOO_LONG"));
    }

    @Test
    void keepUntilNeedsBothTheDateAndTheStoredYears() {
        assertThat(ScheduleRegisterRules.keepUntil(LocalDate.of(2026, 2, 28), 3)).isEqualTo(LocalDate.of(2029, 2, 28));
        assertThat(ScheduleRegisterRules.keepUntil(null, 3)).isNull();
        assertThat(ScheduleRegisterRules.keepUntil(LocalDate.of(2026, 2, 28), null)).isNull();
    }

    @Test
    void joinsThePrescriberAddressOnlyWhenTheMasterHoldsOne() {
        assertThat(ScheduleRegisterRules.prescriberAddress(null, "x", "Town", null, "600001")).isNull();
        assertThat(ScheduleRegisterRules.prescriberAddress("1 Road", " ", "Town", "Town", "600001")).isEqualTo("1 Road, Town, 600001");
    }

    @Test
    void formatsQuantitiesWithoutTrailingZeros() {
        assertThat(ScheduleRegisterRules.quantity(new BigDecimal("2.5000"))).isEqualTo("2.5");
        assertThat(ScheduleRegisterRules.quantity(new BigDecimal("10.0000"))).isEqualTo("10");
        assertThat(ScheduleRegisterRules.quantity(new BigDecimal("1E+2"))).isEqualTo("100");
        assertThat(ScheduleRegisterRules.quantity(null)).isEmpty();
    }
}
