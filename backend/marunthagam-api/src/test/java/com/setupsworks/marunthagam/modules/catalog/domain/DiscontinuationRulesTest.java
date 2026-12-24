package com.setupsworks.marunthagam.modules.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.domain.DiscontinuationRules.Candidate;

import org.junit.jupiter.api.Test;

/** The discontinuation rules without Spring or a database. */
class DiscontinuationRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    @Test
    void todayIsTheIndianDateEvenWhenTheServerIsStillOnTheDayBefore() {
        // 20:00 UTC on 2 Dec is 01:30 IST on 3 Dec.
        Clock clock = Clock.fixed(Instant.parse("2026-12-02T20:00:00Z"), ZoneOffset.UTC);
        assertThat(DiscontinuationRules.today(clock)).isEqualTo(LocalDate.of(2026, 12, 3));
    }

    @Test
    void reasonPatternAcceptsThreeToTwoHundredCharactersAfterTrimming() {
        Pattern p = Pattern.compile(DiscontinuationRules.REASON);
        assertThat(p.matcher("abc").matches()).isTrue();
        assertThat(p.matcher("  Stopped by maker  ").matches()).isTrue();
        assertThat(p.matcher("x".repeat(200)).matches()).isTrue();
        assertThat(p.matcher("  " + "x".repeat(200) + "  ").matches()).isTrue();
        assertThat(p.matcher("x".repeat(201)).matches()).isFalse();
        assertThat(p.matcher("ab").matches()).isFalse();
        assertThat(p.matcher("  ab  ").matches()).isFalse();
        assertThat(p.matcher("   ").matches()).isFalse();
        assertThat(p.matcher("").matches()).isFalse();
        assertThat(p.matcher("bad\u0007text").matches()).isFalse();
    }

    @Test
    void tidyReasonTrimsAndTurnsBlankIntoNull() {
        assertThat(DiscontinuationRules.tidyReason("  Maker stopped  ")).isEqualTo("Maker stopped");
        assertThat(DiscontinuationRules.tidyReason("   ")).isNull();
        assertThat(DiscontinuationRules.tidyReason(null)).isNull();
    }

    @Test
    void todayAndPastDatesAreFineButTomorrowIsRefused() {
        assertThatCode(() -> DiscontinuationRules.checkDateAndReason(TODAY, "Maker stopped", TODAY)).doesNotThrowAnyException();
        assertThatCode(() -> DiscontinuationRules.checkDateAndReason(TODAY.minusYears(3), "Maker stopped", TODAY))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> DiscontinuationRules.checkDateAndReason(TODAY.plusDays(1), "Maker stopped", TODAY))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("CATALOG_ITEM_DISCONTINUE_DATE_FUTURE");
                    assertThat(e.status().value()).isEqualTo(422);
                });
    }

    @Test
    void dateAndReasonAreRequired() {
        assertThatThrownBy(() -> DiscontinuationRules.checkDateAndReason(null, "Maker stopped", TODAY))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat(e.status().value()).isEqualTo(400));
        assertThatThrownBy(() -> DiscontinuationRules.checkDateAndReason(TODAY, null, TODAY))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> DiscontinuationRules.checkDateAndReason(TODAY, "ab", TODAY))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> DiscontinuationRules.checkDateAndReason(TODAY, "x".repeat(201), TODAY))
                .isInstanceOf(MarunthagamException.class);
    }

    @Test
    void anInactiveMedicineCantBeFlagged() {
        assertThatCode(() -> DiscontinuationRules.ensureCanBeFlagged(true)).doesNotThrowAnyException();
        assertThatThrownBy(() -> DiscontinuationRules.ensureCanBeFlagged(false))
                .isInstanceOfSatisfying(MarunthagamException.class,
                        e -> assertThat(e.code()).isEqualTo("CATALOG_ITEM_DISCONTINUE_INACTIVE"));
    }

    @Test
    void aReplacementIsAnotherActiveMedicineThatIsNotDiscontinued() {
        UUID item = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        assertThatCode(() -> DiscontinuationRules.ensureValidReplacement(item, other, new Candidate(true, false)))
                .doesNotThrowAnyException();
        assertInvalid(item, item, new Candidate(true, false), DiscontinuationRules.REPLACEMENT_SELF_MESSAGE);
        assertInvalid(item, other, null, DiscontinuationRules.REPLACEMENT_UNKNOWN_MESSAGE);
        assertInvalid(item, other, new Candidate(false, false), DiscontinuationRules.REPLACEMENT_INACTIVE_MESSAGE);
        assertInvalid(item, other, new Candidate(true, true), DiscontinuationRules.REPLACEMENT_DISCONTINUED_MESSAGE);
    }

    private static void assertInvalid(UUID item, UUID replacement, Candidate found, String message) {
        assertThatThrownBy(() -> DiscontinuationRules.ensureValidReplacement(item, replacement, found))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                    assertThat(e.code()).isEqualTo("CATALOG_ITEM_REPLACEMENT_INVALID");
                    assertThat(e.status().value()).isEqualTo(422);
                    assertThat(e.getMessage()).isEqualTo(message);
                });
    }
}
