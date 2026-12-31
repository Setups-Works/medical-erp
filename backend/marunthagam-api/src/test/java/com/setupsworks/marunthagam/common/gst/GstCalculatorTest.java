package com.setupsworks.marunthagam.common.gst;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.setupsworks.marunthagam.modules.inventory.api.Expiry;
import com.setupsworks.marunthagam.modules.pricing.api.Allocation;
import com.setupsworks.marunthagam.common.gst.GstCalculator.LineInput;
import com.setupsworks.marunthagam.common.gst.GstCalculator.PriceMode;
import com.setupsworks.marunthagam.common.gst.GstCalculator.SplitRounding;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Rules the shared vectors do not exercise: the settings-driven conventions and the guards. */
class GstCalculatorTest {

    private static LineInput exclusive(String rate, String gst) {
        return new LineInput(new BigDecimal(rate), BigDecimal.ONE, null, null, new BigDecimal(gst));
    }

    @Test
    void oddPaisaGoesToTheHeadChosenBySetting() {
        // 5% of 0.30 = 0.015 -> 0.02 GST, an odd paisa to split.
        var cgstFirst = GstCalculator.line(exclusive("0.30", "5"), PriceMode.EXCLUSIVE, true, SplitRounding.CGST_FIRST);
        var sgstFirst = GstCalculator.line(exclusive("0.30", "5"), PriceMode.EXCLUSIVE, true, SplitRounding.SGST_FIRST);
        assertThat(cgstFirst.cgst()).isEqualByComparingTo("0.01");
        assertThat(cgstFirst.cgst().add(cgstFirst.sgst())).isEqualByComparingTo(cgstFirst.gst());
        assertThat(sgstFirst.sgst().add(sgstFirst.cgst())).isEqualByComparingTo(sgstFirst.gst());
    }

    @Test
    void interStateLineCarriesIgstOnly() {
        var r = GstCalculator.line(exclusive("100.00", "18"), PriceMode.EXCLUSIVE, false, SplitRounding.CGST_FIRST);
        assertThat(r.igst()).isEqualByComparingTo("18.00");
        assertThat(r.cgst()).isZero();
        assertThat(r.sgst()).isZero();
    }

    @Test
    void mrpInclusiveBillTotalsExactlyTheMrp() {
        // README finding: GST is rounded first and taxable = total - GST, so the total never drifts from the MRP.
        var r = GstCalculator.line(new LineInput(new BigDecimal("249.00"), BigDecimal.ONE, null, null, new BigDecimal("18")),
                PriceMode.MRP_INCLUSIVE, true, SplitRounding.CGST_FIRST);
        assertThat(r.total()).isEqualByComparingTo("249.00");
    }

    @Test
    void grandTotalRoundsOnceAndRoundOffIsTheDifference() {
        var inv = GstCalculator.invoice(List.of(exclusive("25.60", "5")), PriceMode.EXCLUSIVE, true, SplitRounding.CGST_FIRST, 0);
        assertThat(inv.total()).isEqualByComparingTo("26.88");
        assertThat(inv.grandTotal()).isEqualByComparingTo("27");
        assertThat(inv.roundOff()).isEqualByComparingTo("0.12");
    }

    @Test
    void largestRemainderAlwaysAddsUpToTheTotal() {
        List<BigDecimal> shares = Allocation.largestRemainder(new BigDecimal("0.10"),
                List.of(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE), Allocation.TieBreak.EARLIER_LINE);
        assertThat(shares).extracting(BigDecimal::toPlainString).containsExactly("0.04", "0.03", "0.03");
    }

    @Test
    void expiryRejectsAnythingButMonthSlashYear() {
        assertThatThrownBy(() -> Expiry.status("2026-11", LocalDate.of(2026, 11, 24), BigDecimal.TEN)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Expiry.status("02/2028", LocalDate.of(2028, 2, 29), BigDecimal.TEN).status()).isEqualTo(Expiry.Status.NEAR_EXPIRY);
    }
}
