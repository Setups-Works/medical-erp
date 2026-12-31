package com.setupsworks.marunthagam.modules.taxation.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.Invoice;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.Issue;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.Line;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.RateBook;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.RateRow;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.Result;

import org.junit.jupiter.api.Test;

/** GST-11 checks on synthetic invoices. Rates are made-up test values, not statutory ones. */
class InvoiceGstCheckTest {

    private static final LocalDate DAY = LocalDate.of(2026, 6, 10);
    private static final String SAME_STATE_GSTIN = "33AAAAA1111A1Z3";
    private static final String OTHER_STATE_GSTIN = "29BBBBB2222B1ZD";

    private static final RateBook BOOK = new RateBook(List.of(
            new RateRow("3004", d("7.5"), d("0"), LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30)),
            new RateRow("3004", d("9"), d("0"), LocalDate.of(2026, 7, 1), null),
            new RateRow("30049011", d("2.5"), d("0"), LocalDate.of(2026, 4, 1), null)));

    @Test
    void aCorrectIntraStateInvoiceHasNoIssues() {
        Result r = InvoiceGstCheck.check(intra(line(1, "30049099", "1000", "7.5", "37.50", "37.50", "0", "1075")),
                BOOK);
        assertThat(r.supplyType()).isEqualTo(InvoiceGstCheck.INTRA);
        assertThat(r.issues()).isEmpty();
        assertThat(r.lines().get(0).expected().hsn()).isEqualTo("3004");
    }

    @Test
    void theLongestHsnRowWinsAndTheRateOnTheInvoiceDateApplies() {
        assertThat(BOOK.find("30049011", DAY).orElseThrow().rate()).isEqualByComparingTo("2.5");
        assertThat(BOOK.find("300490", DAY).orElseThrow().hsn()).isEqualTo("3004");
        assertThat(BOOK.find("3004", LocalDate.of(2026, 7, 1)).orElseThrow().rate()).isEqualByComparingTo("9");
        assertThat(BOOK.find("3004", LocalDate.of(2026, 3, 31))).isEmpty();
        assertThat(BOOK.find("3005", DAY)).isEmpty();
        assertThat(RateBook.candidates(List.of("30049011", "3004"))).containsExactly("3004", "300490", "30049011");
    }

    @Test
    void wrongTaxTypeRateAndAmountsAreErrors() {
        // Supplier in another state charging CGST + SGST, at the wrong rate, with a lopsided split.
        Invoice inv = invoice(OTHER_STATE_GSTIN, "29", "1000", "40", "35", "0", "0", "1075",
                line(1, "3004", "1000", "7.5", "40", "35", "0", "1075"));
        assertThat(codes(InvoiceGstCheck.check(inv, BOOK))).containsExactly("WRONG_TAX_TYPE", "CGST_SGST_SPLIT");

        Invoice wrongRate = intra(line(1, "30049011", "1000", "7.5", "37.50", "37.50", "0", "1075"));
        assertThat(codes(InvoiceGstCheck.check(wrongRate, BOOK))).containsExactly("RATE_MISMATCH");

        Invoice wrongTax = invoice(SAME_STATE_GSTIN, "33", "1000", "40", "40", "0", "0", "1080",
                line(1, "3004", "1000", "7.5", "40", "40", "0", "1080"));
        assertThat(codes(InvoiceGstCheck.check(wrongTax, BOOK))).containsExactly("TAX_AMOUNT");
    }

    @Test
    void aPaisaOfRoundingIsAllowed() {
        // 7.5% of 333.33 = 25.00 (24.99975); halves 12.50 / 12.49 differ by one paisa.
        Invoice inv = invoice(SAME_STATE_GSTIN, "33", "333.33", "12.50", "12.49", "0", "0.18", "358.50",
                line(1, "3004", "333.33", "7.5", "12.50", "12.49", "0", "358.32"));
        assertThat(InvoiceGstCheck.check(inv, BOOK).issues()).isEmpty();
    }

    @Test
    void missingHsnOrRateAndBadTotalsAreErrors() {
        Invoice inv = invoice(SAME_STATE_GSTIN, "33", "900", "37.50", "37.50", "0", "0.75", "1000",
                line(1, null, "500", "7.5", "18.75", "18.75", "0", "537.50"),
                line(2, "3005", "500", "7.5", "18.75", "18.75", "0", "540"));
        assertThat(codes(InvoiceGstCheck.check(inv, BOOK))).containsExactly("HSN_MISSING", "HSN_NO_RATE",
                "LINE_TOTAL", "HEADER_TOTALS", "ROUND_OFF_LIMIT", "GRAND_TOTAL");
    }

    @Test
    void supplierGstinAndStateProblems() {
        Invoice badCheck = invoice("33AAAAA1111A1Z4", "33", "1000", "37.50", "37.50", "0", "0", "1075",
                line(1, "3004", "1000", "7.5", "37.50", "37.50", "0", "1075"));
        assertThat(codes(InvoiceGstCheck.check(badCheck, BOOK))).containsExactly("SUPPLIER_GSTIN_INVALID");

        Invoice mismatch = invoice(SAME_STATE_GSTIN, "29", "1000", "37.50", "37.50", "0", "0", "1075",
                line(1, "3004", "1000", "7.5", "37.50", "37.50", "0", "1075"));
        assertThat(codes(InvoiceGstCheck.check(mismatch, BOOK))).containsExactly("SUPPLIER_STATE_MISMATCH");

        Invoice unregistered = invoice(null, null, "1000", "37.50", "37.50", "0", "0", "1075",
                line(1, "3004", "1000", "7.5", "37.50", "37.50", "0", "1075"));
        Result r = InvoiceGstCheck.check(unregistered, BOOK);
        assertThat(r.supplyType()).isEqualTo(InvoiceGstCheck.UNKNOWN);
        assertThat(codes(r)).containsExactly("SUPPLIER_STATE_MISSING", "UNREGISTERED_SUPPLIER_TAX");
        assertThat(r.errors()).isEqualTo(1);
        assertThat(r.warnings()).isEqualTo(1);

        Invoice empty = invoice(SAME_STATE_GSTIN, "33", "0", "0", "0", "0", "0", "0");
        assertThat(codes(InvoiceGstCheck.check(empty, BOOK))).containsExactly("NO_LINES");
    }

    @Test
    void partyGstinChecks() {
        assertThat(InvoiceGstCheck.partyGstin(SAME_STATE_GSTIN, "33")).isEmpty();
        assertThat(InvoiceGstCheck.partyGstin("33AAAAA1111A1Z4", "33").orElseThrow().code()).isEqualTo("GSTIN_INVALID");
        assertThat(InvoiceGstCheck.partyGstin(SAME_STATE_GSTIN, null).orElseThrow().code()).isEqualTo("STATE_MISSING");
        assertThat(InvoiceGstCheck.partyGstin(SAME_STATE_GSTIN, "29").orElseThrow().code()).isEqualTo("STATE_MISMATCH");
    }

    private static Invoice intra(Line line) {
        return invoice(SAME_STATE_GSTIN, "33", line.taxable().toPlainString(), line.cgst().toPlainString(),
                line.sgst().toPlainString(), line.igst().toPlainString(), "0", line.lineTotal().toPlainString(), line);
    }

    private static Invoice invoice(String gstin, String state, String taxable, String cgst, String sgst, String igst,
            String roundOff, String grand, Line... lines) {
        return new Invoice("33", gstin, state, DAY, d(taxable), d(cgst), d(sgst), d(igst), d("0"), d(roundOff),
                d(grand), List.of(lines));
    }

    private static Line line(int no, String hsn, String taxable, String rate, String cgst, String sgst, String igst,
            String total) {
        return new Line(no, "Test medicine " + no, hsn, d(taxable), d(rate), d(cgst), d(sgst), d(igst), d(total));
    }

    private static List<String> codes(Result r) {
        return r.issues().stream().map(Issue::code).toList();
    }

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }
}
