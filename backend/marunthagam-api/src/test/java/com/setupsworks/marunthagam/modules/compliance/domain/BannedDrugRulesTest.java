package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Kind;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Status;

import org.junit.jupiter.api.Test;

/** Banned / recalled drug rules (CAT-12) with synthetic values only. */
class BannedDrugRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

    @Test
    void tidyCollapsesSpacesAndTurnsBlankIntoNull() {
        assertThat(BannedDrugRules.tidy("  Test   Syrup  ")).isEqualTo("Test Syrup");
        assertThat(BannedDrugRules.tidy("   ")).isNull();
        assertThat(BannedDrugRules.tidy(null)).isNull();
    }

    @Test
    void kindAndStatusParseInAnyCase() {
        assertThat(Kind.parse(" recalled ")).contains(Kind.RECALLED);
        assertThat(Kind.parse("banned")).contains(Kind.BANNED);
        assertThat(Kind.parse("other")).isEmpty();
        assertThat(Kind.parse(null)).isEmpty();
        assertThat(Status.parse("lifted")).contains(Status.LIFTED);
        assertThat(Status.parse("x")).isEmpty();
    }

    @Test
    void aBatchIsOnlyForARecall() {
        assertThatCode(() -> BannedDrugRules.batch(Kind.RECALLED, "B1")).doesNotThrowAnyException();
        assertThatCode(() -> BannedDrugRules.batch(Kind.BANNED, null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> BannedDrugRules.batch(Kind.BANNED, "B1")).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.code()).isEqualTo("COMPLIANCE_BANNED_BATCH_ONLY_FOR_RECALL"));
    }

    @Test
    void theNoticeDateCannotBeInTheFuture() {
        assertThatCode(() -> BannedDrugRules.notifiedOn(TODAY, TODAY)).doesNotThrowAnyException();
        assertThatThrownBy(() -> BannedDrugRules.notifiedOn(TODAY.plusDays(1), TODAY))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("COMPLIANCE_BANNED_NOTIFIED_DATE_INVALID"));
    }

    @Test
    void theLiftDateIsBetweenTheNoticeAndToday() {
        LocalDate notified = TODAY.minusDays(10);
        assertThatCode(() -> BannedDrugRules.liftedOn(notified, notified, TODAY)).doesNotThrowAnyException();
        assertThatCode(() -> BannedDrugRules.liftedOn(TODAY, notified, TODAY)).doesNotThrowAnyException();
        for (LocalDate bad : new LocalDate[] { notified.minusDays(1), TODAY.plusDays(1) }) {
            assertThatThrownBy(() -> BannedDrugRules.liftedOn(bad, notified, TODAY))
                    .isInstanceOfSatisfying(MarunthagamException.class,
                            e -> assertThat(e.code()).isEqualTo("COMPLIANCE_BANNED_LIFT_DATE_INVALID"));
        }
    }

    @Test
    void todayIsTheBusinessDayNotUtc() {
        // 20:00 UTC on the 8th is already the 9th in India.
        Clock late = Clock.fixed(Instant.parse("2026-12-08T20:00:00Z"), ZoneOffset.UTC);
        assertThat(BannedDrugRules.today(late)).isEqualTo(LocalDate.of(2026, 12, 9));
    }
}
