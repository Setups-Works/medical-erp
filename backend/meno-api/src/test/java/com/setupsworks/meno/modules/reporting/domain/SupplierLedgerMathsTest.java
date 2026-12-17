package com.setupsworks.meno.modules.reporting.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.modules.reporting.domain.SupplierLedgerMaths.Ageing;
import com.setupsworks.meno.modules.reporting.domain.SupplierLedgerMaths.Doc;
import com.setupsworks.meno.modules.reporting.domain.SupplierLedgerMaths.DocType;
import com.setupsworks.meno.modules.reporting.domain.SupplierLedgerMaths.Row;

import org.junit.jupiter.api.Test;

/** The pure ledger and ageing maths (PTY-06). Synthetic amounts only. */
class SupplierLedgerMathsTest {

    private static final UUID BRANCH = UUID.randomUUID();
    private static final List<Integer> EDGES = List.of(30, 60, 90);
    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 15);

    private static Doc invoice(String date, String amount) {
        return new Doc(DocType.PURCHASE_INVOICE, UUID.randomUUID(), "PI", LocalDate.parse(date), BRANCH, "Main", new BigDecimal(amount));
    }

    private static Doc note(String date, String amount) {
        return new Doc(DocType.DEBIT_NOTE, UUID.randomUUID(), "DN", LocalDate.parse(date), BRANCH, "Main", new BigDecimal(amount));
    }

    private static List<String> amounts(Ageing a) {
        return a.buckets().stream().map(b -> b.amount().toPlainString()).toList();
    }

    @Test
    void runningBalanceGoesUpWithBillsAndDownWithDebitNotes() {
        List<Doc> docs = new ArrayList<>(List.of(note("2026-05-02", "200"), invoice("2026-05-01", "1000.5"), invoice("2026-05-03", "300")));
        docs.sort(SupplierLedgerMaths.ORDER);
        List<Row> rows = SupplierLedgerMaths.rows(new BigDecimal("100"), docs);
        assertThat(rows).extracting(r -> r.balance().toPlainString()).containsExactly("1100.5000", "900.5000", "1200.5000");
        assertThat(rows.get(1).debit().toPlainString()).isEqualTo("200.0000");
        assertThat(rows.get(1).credit().toPlainString()).isEqualTo("0.0000");
    }

    @Test
    void sameDayBillComesBeforeDebitNoteAndBalanceCanGoDebit() {
        List<Doc> docs = new ArrayList<>(List.of(note("2026-05-01", "500"), invoice("2026-05-01", "100")));
        docs.sort(SupplierLedgerMaths.ORDER);
        List<Row> rows = SupplierLedgerMaths.rows(BigDecimal.ZERO, docs);
        assertThat(rows.get(0).doc().type()).isEqualTo(DocType.PURCHASE_INVOICE);
        assertThat(rows.get(1).balance().toPlainString()).isEqualTo("-400.0000");
        assertThat(SupplierLedgerMaths.side(rows.get(1).balance())).isEqualTo("DR");
        assertThat(SupplierLedgerMaths.side(BigDecimal.ZERO)).isEqualTo("NIL");
    }

    @Test
    void openingSignDrNegativeCrPositiveNoneZero() {
        assertThat(SupplierLedgerMaths.signedOpening(new BigDecimal("50"), "CR").toPlainString()).isEqualTo("50.0000");
        assertThat(SupplierLedgerMaths.signedOpening(new BigDecimal("50"), "DR").toPlainString()).isEqualTo("-50.0000");
        assertThat(SupplierLedgerMaths.signedOpening(null, null).toPlainString()).isEqualTo("0.0000");
    }

    @Test
    void moneyRoundsHalfUpToFourPlaces() {
        assertThat(SupplierLedgerMaths.money(new BigDecimal("1.00005")).toPlainString()).isEqualTo("1.0001");
        assertThat(SupplierLedgerMaths.money(new BigDecimal("1.00004")).toPlainString()).isEqualTo("1.0000");
    }

    @Test
    void ageingBucketsByDaysPastDue() {
        // as of 15 Dec: due today = not yet due; 30 late = first bucket; 31 = second; 91 = over 90.
        List<Doc> docs = List.of(invoice("2026-12-15", "1"), invoice("2026-11-15", "10"), invoice("2026-11-14", "100"),
                invoice("2026-09-15", "1000"));
        Ageing a = SupplierLedgerMaths.ageing(BigDecimal.ZERO, docs, Doc::date, AS_OF, EDGES);
        assertThat(a.buckets()).extracting(b -> b.label()).containsExactly("Not yet due", "1 to 30 days", "31 to 60 days", "61 to 90 days", "Over 90 days");
        assertThat(amounts(a)).containsExactly("1.0000", "10.0000", "100.0000", "0.0000", "1000.0000");
        assertThat(a.total().toPlainString()).isEqualTo("1111.0000");
        assertThat(a.buckets().get(4).fromDays()).isEqualTo(91);
        assertThat(a.buckets().get(4).toDays()).isNull();
    }

    @Test
    void debitNotesReduceTheOldestOpenBillsFirst() {
        List<Doc> docs = List.of(invoice("2026-09-01", "1000"), invoice("2026-11-20", "500"), note("2026-12-01", "1200"));
        Ageing a = SupplierLedgerMaths.ageing(BigDecimal.ZERO, docs, Doc::date, AS_OF, EDGES);
        // 1200 clears the oldest bill (1000) and 200 of the newer one (500), which is 25 days late.
        assertThat(amounts(a)).containsExactly("0.0000", "300.0000", "0.0000", "0.0000", "0.0000");
        assertThat(a.total().toPlainString()).isEqualTo("300.0000");
        assertThat(a.unappliedCredit().toPlainString()).isEqualTo("0.0000");
    }

    @Test
    void creditBiggerThanBillsIsReportedAsUnapplied() {
        Ageing a = SupplierLedgerMaths.ageing(BigDecimal.ZERO, List.of(invoice("2026-12-01", "100"), note("2026-12-02", "250")), Doc::date, AS_OF, EDGES);
        assertThat(a.total().toPlainString()).isEqualTo("0.0000");
        assertThat(a.unappliedCredit().toPlainString()).isEqualTo("150.0000");
    }

    @Test
    void creditOpeningIsOldestUndatedAndDebitOpeningIsAppliedFirst() {
        Ageing cr = SupplierLedgerMaths.ageing(new BigDecimal("400"), List.of(invoice("2026-12-10", "100")), Doc::date, AS_OF, EDGES);
        assertThat(amounts(cr)).containsExactly("0.0000", "100.0000", "0.0000", "0.0000", "400.0000"); // 5 days late; the undated opening is oldest
        // a debit opening of 150 takes the 100 bill and leaves 50 unapplied
        Ageing dr = SupplierLedgerMaths.ageing(new BigDecimal("-150"), List.of(invoice("2026-12-10", "100")), Doc::date, AS_OF, EDGES);
        assertThat(dr.total().toPlainString()).isEqualTo("0.0000");
        assertThat(dr.unappliedCredit().toPlainString()).isEqualTo("50.0000");
    }

    @Test
    void dueDateFromCreditDaysAgesLater() {
        List<Doc> docs = List.of(invoice("2026-11-01", "100"));
        Ageing none = SupplierLedgerMaths.ageing(BigDecimal.ZERO, docs, Doc::date, AS_OF, EDGES);
        Ageing credit = SupplierLedgerMaths.ageing(BigDecimal.ZERO, docs, d -> d.date().plusDays(60), AS_OF, EDGES);
        assertThat(amounts(none)).containsExactly("0.0000", "0.0000", "100.0000", "0.0000", "0.0000"); // 44 days late
        assertThat(amounts(credit)).containsExactly("100.0000", "0.0000", "0.0000", "0.0000", "0.0000");
    }

    @Test
    void bucketEdgesAreConfigurable() {
        Ageing a = SupplierLedgerMaths.ageing(BigDecimal.ZERO, List.of(invoice("2026-12-01", "7")), Doc::date, AS_OF, List.of(7, 14));
        assertThat(a.buckets()).extracting(b -> b.label()).containsExactly("Not yet due", "1 to 7 days", "8 to 14 days", "Over 14 days");
        assertThat(amounts(a)).containsExactly("0.0000", "0.0000", "7.0000", "0.0000");
    }

    @Test
    void settleGivesEachBillItsOpenAmountOldestFirst() {
        Doc old = invoice("2026-09-01", "1000");
        Doc newer = invoice("2026-11-20", "500");
        SupplierLedgerMaths.Settlement s = SupplierLedgerMaths.settle(BigDecimal.ZERO,
                List.of(newer, old, note("2026-12-01", "1200")), Doc::date);
        assertThat(s.items()).extracting(i -> i.doc().id()).containsExactly(old.id(), newer.id());
        assertThat(s.items()).extracting(i -> i.open().toPlainString()).containsExactly("0.0000", "300.0000");
        assertThat(s.items().get(1).settled().toPlainString()).isEqualTo("200.0000");
        assertThat(s.unapplied().toPlainString()).isEqualTo("0.0000");
    }

    @Test
    void settleKeepsACreditOpeningAsTheFirstUndatedItem() {
        SupplierLedgerMaths.Settlement s = SupplierLedgerMaths.settle(new BigDecimal("400"),
                List.of(invoice("2026-12-10", "100"), note("2026-12-11", "150")), Doc::date);
        assertThat(s.items().get(0).doc()).isNull();
        assertThat(s.items().get(0).due()).isNull();
        assertThat(s.items()).extracting(i -> i.open().toPlainString()).containsExactly("250.0000", "100.0000");
    }

    @Test
    void daysOverdueIsZeroUntilPastDueAndBucketLabelFollowsTheEdges() {
        assertThat(SupplierLedgerMaths.daysOverdue(LocalDate.parse("2026-12-15"), AS_OF)).isZero();
        assertThat(SupplierLedgerMaths.daysOverdue(LocalDate.parse("2026-12-20"), AS_OF)).isZero();
        assertThat(SupplierLedgerMaths.daysOverdue(LocalDate.parse("2026-11-15"), AS_OF)).isEqualTo(30);
        assertThat(SupplierLedgerMaths.daysOverdue(null, AS_OF)).isZero();
        assertThat(SupplierLedgerMaths.bucketLabel(LocalDate.parse("2026-12-15"), AS_OF, EDGES)).isEqualTo("Not yet due");
        assertThat(SupplierLedgerMaths.bucketLabel(LocalDate.parse("2026-11-15"), AS_OF, EDGES)).isEqualTo("1 to 30 days");
        assertThat(SupplierLedgerMaths.bucketLabel(LocalDate.parse("2026-11-14"), AS_OF, EDGES)).isEqualTo("31 to 60 days");
        assertThat(SupplierLedgerMaths.bucketLabel(LocalDate.parse("2026-09-15"), AS_OF, EDGES)).isEqualTo("Over 90 days");
        assertThat(SupplierLedgerMaths.bucketLabel(null, AS_OF, EDGES)).isEqualTo("Over 90 days");
    }
}
