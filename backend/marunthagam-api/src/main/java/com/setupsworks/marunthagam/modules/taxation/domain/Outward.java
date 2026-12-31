package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** One tax line of an outward document. {@code note} marks a credit note or return; amounts are positive. */
public record Outward(boolean note, UUID docId, String docNo, LocalDate date, String gstin, String pos, BigDecimal docTotal,
        BigDecimal originalTotal, BigDecimal cess, String hsn, BigDecimal qty, BigDecimal rate, BigDecimal taxable,
        BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
}
