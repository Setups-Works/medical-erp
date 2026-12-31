package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** GST on one line of a transfer invoice: IGST across states, else CGST and SGST in equal halves, each rounded half up to the paisa. */
public record TransferTax(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal TWO_HUNDRED = new BigDecimal("200");

    /** {@code rate} is the value of one unit; {@code gstRate} a percentage. */
    public static TransferTax of(BigDecimal qty, BigDecimal rate, BigDecimal gstRate, boolean interState) {
        BigDecimal taxable = qty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal none = BigDecimal.ZERO.setScale(2);
        if (interState) {
            return new TransferTax(taxable, none, none, taxable.multiply(gstRate).divide(HUNDRED, 2, RoundingMode.HALF_UP));
        }
        BigDecimal half = taxable.multiply(gstRate).divide(TWO_HUNDRED, 2, RoundingMode.HALF_UP);
        return new TransferTax(taxable, half, half, none);
    }

    /** Two GSTINs are across states when their state codes (the first two digits) differ. */
    public static boolean interState(String fromGstin, String toGstin) {
        return !fromGstin.substring(0, 2).equals(toGstin.substring(0, 2));
    }
}
