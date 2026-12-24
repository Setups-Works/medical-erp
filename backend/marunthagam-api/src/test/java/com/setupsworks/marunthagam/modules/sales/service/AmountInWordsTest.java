package com.setupsworks.marunthagam.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class AmountInWordsTest {

    @Test
    void writesIndianGroupingAndPaise() {
        assertThat(AmountInWords.rupees(new BigDecimal("0"))).isEqualTo("Rupees Zero Only");
        assertThat(AmountInWords.rupees(new BigDecimal("45.00"))).isEqualTo("Rupees Forty Five Only");
        assertThat(AmountInWords.rupees(new BigDecimal("118.50"))).isEqualTo("Rupees One Hundred Eighteen and Fifty Paise Only");
        assertThat(AmountInWords.rupees(new BigDecimal("12345678.00")))
                .isEqualTo("Rupees One Crore Twenty Three Lakh Forty Five Thousand Six Hundred Seventy Eight Only");
    }
}
