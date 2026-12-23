package com.setupsworks.meno.modules.returns.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;

/** The sums and dates of posting a return. No state, no database. */
public final class ReturnPostingRules {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private ReturnPostingRules() {
    }

    /** The last date a credit note for a sale of {@code invoiceDate} still reduces output tax (April to March year). */
    public static LocalDate taxCutoff(LocalDate invoiceDate, int month, int day) {
        int endYear = invoiceDate.getMonthValue() >= Month.APRIL.getValue() ? invoiceDate.getYear() + 1
                : invoiceDate.getYear();
        return LocalDate.of(endYear, month, day);
    }

    /** GST on a returned purchase value, split the way the invoice charged it. */
    public record Tax(BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
    }

    public static Tax tax(BigDecimal taxable, BigDecimal gstRate, boolean interState) {
        BigDecimal tax = taxable.multiply(gstRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        if (interState) {
            return new Tax(BigDecimal.ZERO, BigDecimal.ZERO, tax);
        }
        BigDecimal half = tax.divide(TWO, 2, RoundingMode.HALF_UP);
        return new Tax(half, tax.subtract(half), BigDecimal.ZERO);
    }

    /** The most a supplier can be debited per unit: what the invoice charged for it. */
    public static BigDecimal billedUnitPrice(BigDecimal billedTaxable, BigDecimal billedQty) {
        return billedTaxable.divide(billedQty, 4, RoundingMode.UP);
    }
}
