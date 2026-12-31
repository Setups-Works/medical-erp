package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Instalment;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Line;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Payment;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Rule;
import com.setupsworks.marunthagam.modules.accounting.service.AdvanceTaxSchedule.Status;

import org.junit.jupiter.api.Test;

class AdvanceTaxScheduleTest {

    private static final LocalDate YEAR = LocalDate.of(2026, 4, 1);
    private static final List<Instalment> FOUR = List.of(at(1, 6, "15"), at(2, 9, "45"), at(3, 12, "75"), at(4, 3, "100"));

    private static Instalment at(int seq, int month, String percent) {
        return new Instalment(seq, month, 15, new BigDecimal(percent));
    }

    private static Payment paid(int year, int month, int day, String amount) {
        return new Payment(LocalDate.of(year, month, day), new BigDecimal(amount));
    }

    @Test
    void theYearStartsInAprilAndTheLastDateIsInTheNextCalendarYear() {
        assertThat(AdvanceTaxSchedule.yearStart(LocalDate.of(2027, 3, 31), 4)).isEqualTo(YEAR);
        assertThat(AdvanceTaxSchedule.yearStart(YEAR, 4)).isEqualTo(YEAR);
        assertThat(FOUR.stream().map(i -> AdvanceTaxSchedule.dueOn(YEAR, i).toString())).containsExactly("2026-06-15", "2026-09-15", "2026-12-15", "2027-03-15");
    }

    @Test
    void eachDateAsksForItsShareOfTheWholeLessWhatWasPaid() {
        List<Line> lines = AdvanceTaxSchedule.lines(YEAR, FOUR, new BigDecimal("100000"), List.of(paid(2026, 6, 15, "15000"), paid(2026, 9, 20, "30000")), LocalDate.of(2026, 12, 23));
        assertThat(lines).extracting(Line::status).containsExactly(Status.PAID, Status.PAID_LATE, Status.OVERDUE, Status.DUE);
        assertThat(lines).extracting(l -> l.toPay().setScale(2).toPlainString()).containsExactly("0.00", "0.00", "30000.00", "55000.00");
    }

    @Test
    void aDateIsNotMissedOnTheDayItself() {
        assertThat(AdvanceTaxSchedule.lines(YEAR, FOUR, new BigDecimal("100000"), List.of(), LocalDate.of(2026, 6, 15)).getFirst().status()).isEqualTo(Status.DUE);
        assertThat(AdvanceTaxSchedule.lines(YEAR, FOUR, new BigDecimal("100000"), List.of(), LocalDate.of(2026, 6, 16)).getFirst().status()).isEqualTo(Status.OVERDUE);
    }

    @Test
    void sharesAreRoundedToPaiseAndTheLastIsTheWholeAmount() {
        List<Line> lines = AdvanceTaxSchedule.lines(YEAR, FOUR, new BigDecimal("10000.33"), List.of(), YEAR);
        assertThat(lines).extracting(l -> l.target().toPlainString()).containsExactly("1500.05", "4500.15", "7500.25", "10000.33");
    }

    @Test
    void advanceTaxIsNeededFromTheMinimumAfterTaxDeducted() {
        Rule rule = new Rule(YEAR, 4, new BigDecimal("10000"), "law");
        assertThat(AdvanceTaxSchedule.needed(AdvanceTaxSchedule.payable(new BigDecimal("15000"), new BigDecimal("5000")), rule)).isTrue();
        assertThat(AdvanceTaxSchedule.needed(AdvanceTaxSchedule.payable(new BigDecimal("15000"), new BigDecimal("5000.01")), rule)).isFalse();
        assertThat(AdvanceTaxSchedule.payable(new BigDecimal("100"), new BigDecimal("500"))).isZero();
    }
}
