package com.setupsworks.marunthagam.modules.purchase.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PurchaseInvoiceStatusTest {

    @Test
    void parsesAnyCaseAndIgnoresSurroundingSpaces() {
        assertThat(PurchaseInvoiceStatus.parse("posted")).contains(PurchaseInvoiceStatus.POSTED);
        assertThat(PurchaseInvoiceStatus.parse(" Draft ")).contains(PurchaseInvoiceStatus.DRAFT);
        assertThat(PurchaseInvoiceStatus.parse("REVERSED")).contains(PurchaseInvoiceStatus.REVERSED);
    }

    @Test
    void anythingElseIsEmpty() {
        assertThat(PurchaseInvoiceStatus.parse("CANCELLED")).isEmpty();
        assertThat(PurchaseInvoiceStatus.parse("")).isEmpty();
        assertThat(PurchaseInvoiceStatus.parse(null)).isEmpty();
    }
}
