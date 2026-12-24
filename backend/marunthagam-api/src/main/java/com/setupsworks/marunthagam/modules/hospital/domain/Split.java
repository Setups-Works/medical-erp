package com.setupsworks.marunthagam.modules.hospital.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Who pays an IP bill (INT-13): the patient pays the co-pay percentage, the payer the rest, so the two always add up. */
public record Split(BigDecimal patient, BigDecimal payer) {

    public static Split of(BigDecimal net, BigDecimal copayPct, boolean hasPayer) {
        BigDecimal total = net.setScale(2, RoundingMode.HALF_UP);
        BigDecimal patient = hasPayer ? total.multiply(copayPct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP) : total;
        return new Split(patient, total.subtract(patient));
    }
}
