package com.setupsworks.marunthagam.common.money;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.DocType;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.Row;

import org.junit.jupiter.api.Test;

/** The pure customer-ledger maths (PTY-06). Synthetic amounts only. */
class CustomerLedgerMathsTest {

    private static final UUID BRANCH = UUID.randomUUID();

    private static Doc invoice(String date, String amount) {
        return new Doc(DocType.SALES_INVOICE, UUID.randomUUID(), "INV", LocalDate.parse(date), BRANCH, "Main", new BigDecimal(amount));
    }

    private static Doc note(String date, String amount) {
        return new Doc(DocType.CREDIT_NOTE, UUID.randomUUID(), "CN", LocalDate.parse(date), BRANCH, "Main", new BigDecimal(amount));
    }

    @Test
    void runningBalanceGoesUpWithInvoicesAndDownWithCreditNotes() {
        List<Doc> docs = new ArrayList<>(List.of(note("2026-05-02", "200"), invoice("2026-05-01", "1000.5"), invoice("2026-05-03", "300")));
        docs.sort(CustomerLedgerMaths.ORDER);
        List<Row> rows = CustomerLedgerMaths.rows(new BigDecimal("100"), docs);
        assertThat(rows).extracting(r -> r.balance().toPlainString()).containsExactly("1100.5000", "900.5000", "1200.5000");
        assertThat(rows.get(0).debit().toPlainString()).isEqualTo("1000.5000");
        assertThat(rows.get(0).credit().toPlainString()).isEqualTo("0.0000");
        assertThat(rows.get(1).debit().toPlainString()).isEqualTo("0.0000");
        assertThat(rows.get(1).credit().toPlainString()).isEqualTo("200.0000");
    }

    @Test
    void closingEqualsOpeningPlusDebitsMinusCreditsTo4dp() {
        List<Doc> docs = new ArrayList<>(List.of(invoice("2026-05-01", "10.12345"), invoice("2026-05-02", "0.00005"), note("2026-05-03", "3.3333")));
        docs.sort(CustomerLedgerMaths.ORDER);
        BigDecimal opening = new BigDecimal("7.0001");
        List<Row> rows = CustomerLedgerMaths.rows(opening, docs);
        BigDecimal debits = rows.stream().map(Row::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credits = rows.stream().map(Row::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(rows.get(rows.size() - 1).balance()).isEqualByComparingTo(opening.add(debits).subtract(credits));
        assertThat(CustomerLedgerMaths.net(docs).add(opening)).isEqualByComparingTo(rows.get(rows.size() - 1).balance());
    }

    @Test
    void sameDayInvoiceComesBeforeCreditNoteAndBalanceCanGoCredit() {
        List<Doc> docs = new ArrayList<>(List.of(note("2026-05-01", "500"), invoice("2026-05-01", "100")));
        docs.sort(CustomerLedgerMaths.ORDER);
        List<Row> rows = CustomerLedgerMaths.rows(BigDecimal.ZERO, docs);
        assertThat(rows.get(0).doc().type()).isEqualTo(DocType.SALES_INVOICE);
        assertThat(rows.get(1).balance().toPlainString()).isEqualTo("-400.0000");
        assertThat(CustomerLedgerMaths.side(rows.get(1).balance())).isEqualTo("CR");
        assertThat(CustomerLedgerMaths.side(new BigDecimal("1"))).isEqualTo("DR");
        assertThat(CustomerLedgerMaths.side(BigDecimal.ZERO)).isEqualTo("NIL");
    }

    @Test
    void openingSignDrPositiveCrNegativeNoneZero() {
        assertThat(CustomerLedgerMaths.signedOpening(new BigDecimal("50"), "DR").toPlainString()).isEqualTo("50.0000");
        assertThat(CustomerLedgerMaths.signedOpening(new BigDecimal("50"), "CR").toPlainString()).isEqualTo("-50.0000");
        assertThat(CustomerLedgerMaths.signedOpening(null, null).toPlainString()).isEqualTo("0.0000");
    }

    private static final List<Integer> EDGES = List.of(30, 60, 90);

    @Test
    void dueDateIsInvoiceDatePlusCreditDaysOrTheInvoiceDate() {
        assertThat(CustomerLedgerMaths.due(LocalDate.parse("2026-05-01"), 30)).isEqualTo(LocalDate.parse("2026-05-31"));
        assertThat(CustomerLedgerMaths.due(LocalDate.parse("2026-05-01"), 0)).isEqualTo(LocalDate.parse("2026-05-01"));
        assertThat(CustomerLedgerMaths.due(LocalDate.parse("2026-05-01"), null)).isEqualTo(LocalDate.parse("2026-05-01"));
    }

    @Test
    void creditNotesClearTheOldestInvoicesFirst() {
        Doc a = invoice("2026-01-01", "100");
        Doc b = invoice("2026-02-01", "200");
        var settlement = CustomerLedgerMaths.settle(BigDecimal.ZERO.setScale(4), List.of(b, a, note("2026-03-01", "150")), 0);
        assertThat(settlement.items()).extracting(i -> i.doc().id()).containsExactly(a.id(), b.id());
        assertThat(settlement.items()).extracting(i -> i.open().toPlainString()).containsExactly("0.0000", "150.0000");
        assertThat(settlement.items().get(1).settledByCredits().toPlainString()).isEqualTo("50.0000");
        assertThat(settlement.unapplied().toPlainString()).isEqualTo("0.0000");
    }

    @Test
    void drOpeningIsTheOldestAmountAndCrOpeningIsACredit() {
        Doc a = invoice("2026-01-01", "100");
        var dr = CustomerLedgerMaths.settle(new BigDecimal("40.0000"), List.of(a, note("2026-02-01", "60")), 0);
        assertThat(dr.items().get(0).doc()).isNull();
        assertThat(dr.items()).extracting(i -> i.open().toPlainString()).containsExactly("0.0000", "80.0000");
        var cr = CustomerLedgerMaths.settle(new BigDecimal("-30.0000"), List.of(a), 0);
        assertThat(cr.items()).extracting(i -> i.open().toPlainString()).containsExactly("70.0000");
    }

    @Test
    void creditBeyondEverythingOwedIsUnapplied() {
        var s = CustomerLedgerMaths.settle(BigDecimal.ZERO.setScale(4), List.of(invoice("2026-01-01", "100"), note("2026-02-01", "130")), 0);
        assertThat(s.items().get(0).open().toPlainString()).isEqualTo("0.0000");
        assertThat(s.unapplied().toPlainString()).isEqualTo("30.0000");
    }

    @Test
    void ageingBucketsFollowDaysPastDueWithBoundaries() {
        LocalDate asOf = LocalDate.parse("2026-12-15");
        // credit days 10: due = date + 10. late days: 0, 1, 30, 31, 90, 91
        List<Doc> docs = List.of(invoice("2026-12-05", "1"), invoice("2026-12-04", "2"), invoice("2026-11-05", "3"),
                invoice("2026-11-04", "4"), invoice("2026-09-06", "5"), invoice("2026-09-05", "6"));
        var ageing = CustomerLedgerMaths.ageing(BigDecimal.ZERO.setScale(4), docs, 10, asOf, EDGES);
        assertThat(ageing.buckets()).extracting(b -> b.amount().toPlainString())
                .containsExactly("1.0000", "5.0000", "4.0000", "5.0000", "6.0000");
        assertThat(ageing.total().toPlainString()).isEqualTo("21.0000");
        assertThat(ageing.buckets().get(4).label()).isEqualTo("Over 90 days");
    }
}
