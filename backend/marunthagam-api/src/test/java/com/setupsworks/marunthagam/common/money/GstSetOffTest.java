package com.setupsworks.marunthagam.common.money;

import static com.setupsworks.marunthagam.common.money.GstSetOff.Head.CESS;
import static com.setupsworks.marunthagam.common.money.GstSetOff.Head.CGST;
import static com.setupsworks.marunthagam.common.money.GstSetOff.Head.IGST;
import static com.setupsworks.marunthagam.common.money.GstSetOff.Head.SGST;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** The order of CBIC Circular 98/17/2019-GST, as seeded in gst_credit_utilisation. */
class GstSetOffTest {

    private static final List<GstSetOff.Rule> RULES = List.of(new GstSetOff.Rule(1, IGST, IGST),
            new GstSetOff.Rule(2, IGST, CGST), new GstSetOff.Rule(2, IGST, SGST), new GstSetOff.Rule(4, CGST, CGST),
            new GstSetOff.Rule(5, CGST, IGST), new GstSetOff.Rule(6, SGST, SGST), new GstSetOff.Rule(7, SGST, IGST),
            new GstSetOff.Rule(8, CESS, CESS));

    private static Map<GstSetOff.Head, BigDecimal> tax(String igst, String cgst, String sgst, String cess) {
        return Map.of(IGST, new BigDecimal(igst), CGST, new BigDecimal(cgst), SGST, new BigDecimal(sgst), CESS,
                new BigDecimal(cess));
    }

    private static String payable(Map<GstSetOff.Head, BigDecimal> out, Map<GstSetOff.Head, BigDecimal> in) {
        return GstSetOff.payable(out, in, RULES).stripTrailingZeros().toPlainString();
    }

    @Test
    void theCircularsIllustrationLeavesNothingToPay() {
        assertThat(payable(tax("1000", "300", "300", "0"), tax("1300", "200", "200", "0"))).isEqualTo("0");
    }

    @Test
    void centralCreditNeverPaysStateTax() {
        assertThat(payable(tax("0", "0", "100", "0"), tax("0", "100", "0", "0"))).isEqualTo("100");
    }

    @Test
    void integratedCreditFillsTheHeadThatItsOwnCreditCannotCover() {
        assertThat(payable(tax("0", "100", "100", "0"), tax("100", "100", "0", "0"))).isEqualTo("0");
    }

    @Test
    void cessCreditPaysOnlyCessAndSurplusCreditIsNotARefund() {
        assertThat(payable(tax("0", "50", "50", "10"), tax("0", "500", "500", "0"))).isEqualTo("10");
    }
}
