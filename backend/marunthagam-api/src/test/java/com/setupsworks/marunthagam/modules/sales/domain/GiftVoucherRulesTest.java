package com.setupsworks.marunthagam.modules.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucherRules.State;

import org.junit.jupiter.api.Test;

class GiftVoucherRulesTest {

    private static final LocalDate LAST = LocalDate.of(2026, 12, 31);

    @Test
    void aCodeSurvivesBeingReadOutAndTyped() {
        String code = GiftVoucherRules.newCode(new SecureRandom());
        assertThat(code).matches("[A-HJ-NP-Z2-9]{12}");
        assertThat(GiftVoucherRules.code(" " + GiftVoucherRules.shown(code).toLowerCase(java.util.Locale.ROOT) + " ")).isEqualTo(code);
        assertThat(GiftVoucherRules.code("ABCD-EFGH-JKL0")).isNull();
        assertThat(GiftVoucherRules.code("ABCD")).isNull();
        assertThat(GiftVoucherRules.code(null)).isNull();
        assertThat(GiftVoucherRules.masked("ABCDEFGHJKLM")).isEqualTo("…JKLM");
    }

    @Test
    void theLastDayCounts() {
        assertThat(GiftVoucherRules.state("ACTIVE", BigDecimal.ONE, LAST, LAST)).isEqualTo(State.ACTIVE);
        assertThat(GiftVoucherRules.state("ACTIVE", BigDecimal.ONE, LAST, LAST.plusDays(1))).isEqualTo(State.EXPIRED);
        assertThat(GiftVoucherRules.state("ACTIVE", new BigDecimal("0.0000"), LAST, LAST.plusDays(1))).isEqualTo(State.USED);
        assertThat(GiftVoucherRules.state("CANCELLED", BigDecimal.ZERO, LAST, LAST)).isEqualTo(State.CANCELLED);
    }

    @Test
    void onlyTheCompanyThatSoldItTakesIt() {
        UUID company = UUID.randomUUID();
        assertThat(GiftVoucherRules.problem(State.ACTIVE, LAST, company, company)).isNull();
        assertThat(GiftVoucherRules.problem(State.ACTIVE, LAST, company, UUID.randomUUID())).contains("another company");
        assertThat(GiftVoucherRules.problem(State.EXPIRED, LAST, company, company)).isEqualTo("This voucher expired on 31/12/2026.");
    }
}
