package com.setupsworks.marunthagam.modules.taxation.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class GstCreditUseTest {

    private static TaxSum sum(String igst, String cgst, String sgst) {
        return new TaxSum().add(1, null, new BigDecimal(igst), new BigDecimal(cgst), new BigDecimal(sgst), null);
    }

    @Test
    void cgstCreditNeverPaysSgst() {
        assertThat(GstReturnService.cash(sum("0", "0", "100"), sum("0", "100", "0"))).isEqualByComparingTo("100");
    }

    @Test
    void igstCreditPaysAnyHead() {
        assertThat(GstReturnService.cash(sum("10", "50", "50"), sum("110", "0", "0"))).isEqualByComparingTo("0");
    }

    @Test
    void invoiceNumbersMatchWithoutPunctuation() {
        assertThat(Gstr2bService.key("X", "INV/001")).isEqualTo(Gstr2bService.key("X", "inv-001"));
    }
}
