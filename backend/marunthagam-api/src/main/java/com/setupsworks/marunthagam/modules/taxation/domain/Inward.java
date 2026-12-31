package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** One tax line of an inward document; {@code invoiceId} is the purchase the credit belongs to. Amounts are positive. */
public record Inward(boolean note, UUID invoiceId, String invoiceNo, LocalDate date, String gstin, String supplier,
        BigDecimal cess, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, boolean inputCredit,
        BigDecimal rate) {
}
