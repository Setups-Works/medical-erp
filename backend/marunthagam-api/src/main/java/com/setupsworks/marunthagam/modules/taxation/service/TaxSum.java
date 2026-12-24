package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** A running total of taxable value and tax heads. */
final class TaxSum {

    BigDecimal taxable = BigDecimal.ZERO;
    BigDecimal igst = BigDecimal.ZERO;
    BigDecimal cgst = BigDecimal.ZERO;
    BigDecimal sgst = BigDecimal.ZERO;
    BigDecimal cess = BigDecimal.ZERO;

    TaxSum add(int sign, BigDecimal t, BigDecimal i, BigDecimal c, BigDecimal s, BigDecimal ce) {
        BigDecimal k = BigDecimal.valueOf(sign);
        taxable = taxable.add(zero(t).multiply(k));
        igst = igst.add(zero(i).multiply(k));
        cgst = cgst.add(zero(c).multiply(k));
        sgst = sgst.add(zero(s).multiply(k));
        cess = cess.add(zero(ce).multiply(k));
        return this;
    }

    BigDecimal tax() {
        return igst.add(cgst).add(sgst).add(cess);
    }

    static BigDecimal zero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    static String money(BigDecimal v) {
        return zero(v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
