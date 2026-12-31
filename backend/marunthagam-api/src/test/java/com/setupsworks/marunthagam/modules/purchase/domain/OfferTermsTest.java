package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class OfferTermsTest {

    private static final OfferTerms LISTED = terms("100", "5", "10", "1", false);

    @Test
    void withoutAContractTheListStands() {
        assertThat(OfferTerms.of(LISTED, null)).isEqualTo(LISTED);
    }

    @Test
    void theAgreedRateIsUsedOnlyWhenItIsCheaper() {
        assertThat(OfferTerms.of(LISTED, terms("90", "0", null, null, true))).isEqualTo(terms("90", "0", "10", "1", true));
        assertThat(OfferTerms.of(LISTED, terms("96", "0", null, null, true))).isEqualTo(LISTED);
    }

    @Test
    void anAgreedDiscountAloneAppliesToTheListedRate() {
        assertThat(OfferTerms.of(LISTED, terms(null, "8", null, null, true))).isEqualTo(terms("100", "8", "10", "1", true));
        assertThat(OfferTerms.of(LISTED, terms(null, "0", null, null, true))).isEqualTo(LISTED);
    }

    @Test
    void anAgreedSchemeReplacesTheListedOne() {
        assertThat(OfferTerms.of(LISTED, terms(null, "0", "5", "1", true))).isEqualTo(terms("100", "5", "5", "1", false));
    }

    private static OfferTerms terms(String rate, String pct, String buy, String free, boolean contract) {
        return new OfferTerms(n(rate), n(pct), n(buy), n(free), contract);
    }

    private static BigDecimal n(String v) {
        return v == null ? null : new BigDecimal(v);
    }
}
