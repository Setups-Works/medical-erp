package com.setupsworks.marunthagam.modules.subscription.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** LIC-11: the invoice series belongs to the April-to-March year. */
class LicenseInvoiceServiceTest {

    @Test
    void theFinancialYearTurnsOnFirstApril() {
        assertThat(LicenseInvoiceService.financialYear(LocalDate.of(2027, 3, 31))).isEqualTo("26-27");
        assertThat(LicenseInvoiceService.financialYear(LocalDate.of(2027, 4, 1))).isEqualTo("27-28");
        assertThat(LicenseInvoiceService.financialYear(LocalDate.of(2099, 12, 1))).isEqualTo("99-00");
    }
}
