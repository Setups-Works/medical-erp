package com.setupsworks.marunthagam.modules.purchase.api;

import java.math.BigDecimal;
import java.util.List;

/**
 * GST on a purchase invoice (rates exclusive of tax). Declared here and implemented by {@code taxation}, which already
 * depends on purchase, so the maths stays the shared calculator's (CALCULATIONS.md) without a module cycle.
 */
public interface PurchaseTax {

    record Line(BigDecimal rate, BigDecimal qty, BigDecimal schemePct, BigDecimal discountPct, BigDecimal gstRate,
            BigDecimal cashDiscountPct, BigDecimal specialDiscountPct) {
    }

    /** {@code scheme} and {@code discount} are amounts taken off the line's gross, in that order. */
    record LineAmounts(BigDecimal scheme, BigDecimal discount, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal total) {
    }

    record Amounts(List<LineAmounts> lines, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
            BigDecimal roundOff, BigDecimal grandTotal) {
    }

    /** {@code intraState}: CGST + SGST, else IGST. {@code wholeRupees}: round the grand total to rupees, else paise. */
    Amounts compute(List<Line> lines, boolean intraState, boolean wholeRupees);

    /** As above, with the order the scheme % and the trade discount % are taken (tenant setting, PRC-05). */
    Amounts compute(List<Line> lines, boolean intraState, boolean wholeRupees, boolean tradeFirst);
}
