package com.setupsworks.marunthagam.modules.taxation.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules.Grouped;
import com.setupsworks.marunthagam.modules.taxation.domain.HsnSummaryRules.ItemLines;

import org.junit.jupiter.api.Test;

/** GST-02 grouping without a database. Placeholder codes and rates, not statutory values. */
class HsnSummaryRulesTest {

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final UUID C = UUID.randomUUID();

    private static ItemLines lines(String hsn, UUID item, String name, String unit, String rate, long count, String qty,
            String free, String taxable, String cgst, String sgst, String igst, String total) {
        return new ItemLines(hsn, item, name, unit, unit == null ? null : unit + " label", new BigDecimal(rate), count,
                new BigDecimal(qty), new BigDecimal(free), new BigDecimal(taxable), new BigDecimal(cgst),
                new BigDecimal(sgst), new BigDecimal(igst), new BigDecimal(total));
    }

    @Test
    void groupsByHsnUnitAndRateAndAddsFreeQuantity() {
        Grouped g = HsnSummaryRules.group(List.of(
                lines("3004", A, "Syrup A", "BTL", "5.0000", 2, "10.0000", "1.0000", "100.0000", "2.5000", "2.5000", "0.0000", "105.0000"),
                lines("3004", B, "Syrup B", "BTL", "5", 1, "4.0000", "0.0000", "50.0000", "0.0000", "0.0000", "2.5000", "52.5000"),
                // same HSN, other rate and other unit: separate rows
                lines("3004", C, "Tablet C", "STRIP", "12.0000", 1, "3.0000", "0.0000", "30.0000", "1.8000", "1.8000", "0.0000", "33.6000"),
                lines("3004", C, "Tablet C", "STRIP", "5.0000", 1, "1.0000", "0.0000", "10.0000", "0.2500", "0.2500", "0.0000", "10.5000")));

        assertThat(g.groups()).hasSize(3);
        var first = g.groups().get(0);
        assertThat(first.hsn()).isEqualTo("3004");
        assertThat(first.rate()).isEqualByComparingTo("5");
        assertThat(first.rate().toPlainString()).isEqualTo("5.00");
        assertThat(first.unitCode()).isEqualTo("BTL");
        assertThat(first.description()).isEqualTo("2 medicines");
        assertThat(first.itemCount()).isEqualTo(2);
        assertThat(first.lineCount()).isEqualTo(3);
        assertThat(first.totalQty().toPlainString()).isEqualTo("15.0000");
        assertThat(first.taxable().toPlainString()).isEqualTo("150.0000");
        assertThat(first.cgst().toPlainString()).isEqualTo("2.5000");
        assertThat(first.igst().toPlainString()).isEqualTo("2.5000");
        assertThat(first.totalValue().toPlainString()).isEqualTo("157.5000");
        assertThat(first.cess().toPlainString()).isEqualTo("0.0000");
        // rate ascending within the HSN
        assertThat(g.groups().get(1).rate()).isEqualByComparingTo("5");
        assertThat(g.groups().get(1).unitCode()).isEqualTo("STRIP");
        assertThat(g.groups().get(1).description()).isEqualTo("Tablet C");
        assertThat(g.groups().get(2).rate()).isEqualByComparingTo("12");
    }

    @Test
    void totalsAddUpAndNoHsnLinesAreFlaggedAndLast() {
        Grouped g = HsnSummaryRules.group(List.of(
                lines(null, A, "No code", null, "5.0000", 2, "2.0000", "0.0000", "20.0000", "0.5000", "0.5000", "0.0000", "21.0000"),
                lines("", B, "Blank code", null, "5.0000", 1, "1.0000", "0.0000", "10.0000", "0.2500", "0.2500", "0.0000", "10.5000"),
                lines("2106", C, "Other", "PCS", "18.0000", 1, "1.0000", "0.0000", "0.1000", "0.0100", "0.0100", "0.0000", "0.1200")));

        assertThat(g.groups()).hasSize(2);
        assertThat(g.groups().get(0).hsn()).isEqualTo("2106");
        assertThat(g.groups().get(0).missing()).isFalse();
        var missing = g.groups().get(1);
        assertThat(missing.missing()).isTrue();
        assertThat(missing.hsn()).isNull();
        assertThat(missing.unitCode()).isNull();
        assertThat(missing.lineCount()).isEqualTo(3);
        var t = g.totals();
        assertThat(t.lineCount()).isEqualTo(4);
        assertThat(t.missingHsnLines()).isEqualTo(3);
        // 0.1 style sums stay exact (no double maths)
        assertThat(t.taxable().toPlainString()).isEqualTo("30.1000");
        assertThat(t.cgst().toPlainString()).isEqualTo("0.7600");
        assertThat(t.sgst().toPlainString()).isEqualTo("0.7600");
        assertThat(t.igst().toPlainString()).isEqualTo("0.0000");
        assertThat(t.totalTax().toPlainString()).isEqualTo("1.5200");
        assertThat(t.totalValue().toPlainString()).isEqualTo("31.6200");
    }

    @Test
    void emptyInputGivesZeroTotals() {
        Grouped g = HsnSummaryRules.group(List.of());
        assertThat(g.groups()).isEmpty();
        assertThat(g.totals().totalValue().toPlainString()).isEqualTo("0.0000");
        assertThat(g.totals().lineCount()).isZero();
    }

    @Test
    void sortsByHsnThenRate() {
        Grouped g = HsnSummaryRules.group(List.of(
                lines("9999", A, "Z", "PCS", "5", 1, "1", "0", "1", "0", "0", "0", "1"),
                lines("1111", B, "Y", "PCS", "18", 1, "1", "0", "1", "0", "0", "0", "1"),
                lines("1111", C, "X", "PCS", "5", 1, "1", "0", "1", "0", "0", "0", "1")));
        assertThat(g.groups()).extracting(x -> x.hsn() + "@" + x.rate().intValue())
                .containsExactly("1111@5", "1111@18", "9999@5");
    }

    @Test
    void rangeRules() {
        LocalDate d = LocalDate.of(2026, 6, 1);
        assertThat(HsnSummaryRules.orderValid(d, d)).isTrue();
        assertThat(HsnSummaryRules.orderValid(d.plusDays(1), d)).isFalse();
        assertThat(HsnSummaryRules.orderValid(null, d)).isFalse();
        assertThat(HsnSummaryRules.days(d, d)).isEqualTo(1);
        assertThat(HsnSummaryRules.days(d, d.plusDays(29))).isEqualTo(30);
    }
}
