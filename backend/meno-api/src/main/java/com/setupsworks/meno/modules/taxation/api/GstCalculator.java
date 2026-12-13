package com.setupsworks.meno.modules.taxation.api;

import static com.setupsworks.meno.common.money.Decimals.div;
import static com.setupsworks.meno.common.money.Decimals.orZero;
import static com.setupsworks.meno.common.money.Decimals.round;
import static com.setupsworks.meno.common.money.Decimals.sum;

import java.math.BigDecimal;
import java.util.List;

/**
 * GST and line pricing, CALCULATIONS.md sections 2 to 4. Pure maths: no database, no Spring. Java twin of
 * {@code calcLine} / {@code calcInvoice} in packages/billing-engine; both pass contracts/test-vectors/**.
 *
 * <p>GST rates, the split rounding head and the grand-total rounding are parameters. The caller reads them from tenant
 * settings or the tax tables; nothing here knows a rate.
 */
public final class GstCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private GstCalculator() {
    }

    /** How a line's rate is stated: MRP including GST (retail) or exclusive of GST (PTR / purchase). */
    public enum PriceMode { MRP_INCLUSIVE, EXCLUSIVE }

    /** Tenant setting {@code gst.split_rounding}: which head takes the odd paisa. */
    public enum SplitRounding { CGST_FIRST, SGST_FIRST }

    /** {@code discountPct} and {@code schemePct} may be null (treated as zero). */
    public record LineInput(BigDecimal rate, BigDecimal qty, BigDecimal discountPct, BigDecimal schemePct, BigDecimal gstRate) {
    }

    public record LineResult(BigDecimal gross, BigDecimal scheme, BigDecimal discount, BigDecimal taxable, BigDecimal gst,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal total) {
    }

    public record InvoiceResult(List<LineResult> lines, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
            BigDecimal total, BigDecimal roundOff, BigDecimal grandTotal) {
    }

    /**
     * One line: scheme % first, then trade discount on what is left, 4-dp intermediates, GST rounded to 2 dp per line,
     * CGST/SGST split per the setting. MRP-inclusive lines round GST first and set taxable = amount - GST (README finding).
     */
    public static LineResult line(LineInput l, PriceMode mode, boolean intraState, SplitRounding split) {
        BigDecimal g = l.gstRate();
        BigDecimal gross = round(l.rate().multiply(l.qty()), 4);
        BigDecimal scheme = round(div(gross.multiply(orZero(l.schemePct())), HUNDRED), 4);
        BigDecimal discount = round(div(gross.subtract(scheme).multiply(orZero(l.discountPct())), HUNDRED), 4);
        BigDecimal amount = gross.subtract(scheme).subtract(discount);
        BigDecimal taxable;
        BigDecimal gst;
        if (mode == PriceMode.MRP_INCLUSIVE) {
            BigDecimal taxable4 = round(div(amount.multiply(HUNDRED), g.add(HUNDRED)), 4);
            gst = round(amount.subtract(taxable4), 2);
            taxable = amount.subtract(gst);
        } else {
            taxable = amount;
            gst = round(div(taxable.multiply(g), HUNDRED), 2);
        }
        BigDecimal half = round(div(gst, BigDecimal.TWO), 2);
        BigDecimal first = split == SplitRounding.CGST_FIRST ? half : gst.subtract(half);
        BigDecimal cgst = intraState ? first : BigDecimal.ZERO;
        BigDecimal sgst = intraState ? gst.subtract(first) : BigDecimal.ZERO;
        BigDecimal igst = intraState ? BigDecimal.ZERO : gst;
        return new LineResult(gross, scheme, discount, taxable, gst, cgst, sgst, igst, taxable.add(gst));
    }

    /** Whole invoice: sum the stored values, then round the grand total once to {@code roundToPlaces} (tenant setting). */
    public static InvoiceResult invoice(List<LineInput> inputs, PriceMode mode, boolean intraState, SplitRounding split, int roundToPlaces) {
        List<LineResult> lines = inputs.stream().map(l -> line(l, mode, intraState, split)).toList();
        BigDecimal total = sum(lines.stream().map(LineResult::total).toList());
        BigDecimal grand = round(total, roundToPlaces);
        return new InvoiceResult(lines,
                sum(lines.stream().map(LineResult::taxable).toList()),
                sum(lines.stream().map(LineResult::cgst).toList()),
                sum(lines.stream().map(LineResult::sgst).toList()),
                sum(lines.stream().map(LineResult::igst).toList()),
                total, grand.subtract(total), grand);
    }
}
