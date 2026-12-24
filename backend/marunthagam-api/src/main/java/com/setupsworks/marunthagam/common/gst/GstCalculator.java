package com.setupsworks.marunthagam.common.gst;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.orZero;
import static com.setupsworks.marunthagam.common.money.Decimals.round;
import static com.setupsworks.marunthagam.common.money.Decimals.sum;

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

    /**
     * Tenant setting {@code pricing.discount_order} (PRC-05, R-05): which of the two percentages is taken off the gross
     * first. The other is then taken off what is left. The taxable value is the same either way (both are pre-supply
     * discounts under CGST Act s.15(3)); only the printed scheme and discount amounts differ.
     */
    public enum DiscountOrder { SCHEME_FIRST, TRADE_FIRST }

    /**
     * Percentages may be null (treated as zero). Cash then special discount (PTY-27) come off what scheme and trade
     * discount leave, before GST (CALCULATIONS.md section 2).
     */
    public record LineInput(BigDecimal rate, BigDecimal qty, BigDecimal discountPct, BigDecimal schemePct, BigDecimal gstRate,
            BigDecimal cashDiscountPct, BigDecimal specialDiscountPct) {

        public LineInput(BigDecimal rate, BigDecimal qty, BigDecimal discountPct, BigDecimal schemePct, BigDecimal gstRate) {
            this(rate, qty, discountPct, schemePct, gstRate, null, null);
        }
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
        return line(l, mode, intraState, split, DiscountOrder.SCHEME_FIRST);
    }

    /** The scheme and trade discount amounts of a line, 4 dp, the first percentage on the gross, the second on the rest. */
    private static BigDecimal[] discounts(BigDecimal gross, LineInput l, DiscountOrder order) {
        if (order == DiscountOrder.TRADE_FIRST) {
            BigDecimal discount = round(div(gross.multiply(orZero(l.discountPct())), HUNDRED), 4);
            BigDecimal scheme = round(div(gross.subtract(discount).multiply(orZero(l.schemePct())), HUNDRED), 4);
            return new BigDecimal[] {scheme, discount};
        }
        BigDecimal scheme = round(div(gross.multiply(orZero(l.schemePct())), HUNDRED), 4);
        BigDecimal discount = round(div(gross.subtract(scheme).multiply(orZero(l.discountPct())), HUNDRED), 4);
        return new BigDecimal[] {scheme, discount};
    }

    /** Takes the cash discount, then the special discount, each from what is left, 4 dp. */
    private static BigDecimal afterCashAndSpecial(BigDecimal amount, LineInput l) {
        BigDecimal left = amount.subtract(round(div(amount.multiply(orZero(l.cashDiscountPct())), HUNDRED), 4));
        return left.subtract(round(div(left.multiply(orZero(l.specialDiscountPct())), HUNDRED), 4));
    }

    public static LineResult line(LineInput l, PriceMode mode, boolean intraState, SplitRounding split, DiscountOrder order) {
        BigDecimal g = l.gstRate();
        BigDecimal gross = round(l.rate().multiply(l.qty()), 4);
        BigDecimal[] parts = discounts(gross, l, order);
        BigDecimal scheme = parts[0];
        BigDecimal discount = parts[1];
        BigDecimal amount = afterCashAndSpecial(gross.subtract(scheme).subtract(discount), l);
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
        return invoice(inputs, mode, intraState, split, roundToPlaces, DiscountOrder.SCHEME_FIRST);
    }

    public static InvoiceResult invoice(List<LineInput> inputs, PriceMode mode, boolean intraState, SplitRounding split, int roundToPlaces,
            DiscountOrder order) {
        List<LineResult> lines = inputs.stream().map(l -> line(l, mode, intraState, split, order)).toList();
        BigDecimal total = sum(lines.stream().map(LineResult::total).toList());
        BigDecimal grand = round(total, roundToPlaces);
        return new InvoiceResult(lines,
                sum(lines.stream().map(LineResult::taxable).toList()),
                sum(lines.stream().map(LineResult::cgst).toList()),
                sum(lines.stream().map(LineResult::sgst).toList()),
                sum(lines.stream().map(LineResult::igst).toList()),
                total, grand.subtract(total), grand);
    }

    // ------------------------------------------------------------------ cess (GST-01, CALCULATIONS.md section 3a)

    /** A line plus its compensation cess % (an ad valorem rate from the tax table; 0 when the medicine has none). */
    public record CessInput(LineInput line, BigDecimal cessPct) {
    }

    /** {@code total} = taxable + GST + cess. Cess is never split between CGST and SGST. */
    public record CessLineResult(BigDecimal gross, BigDecimal scheme, BigDecimal discount, BigDecimal taxable,
            BigDecimal gst, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess, BigDecimal total) {
    }

    public record CessInvoiceResult(List<CessLineResult> lines, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal cess, BigDecimal total, BigDecimal roundOff, BigDecimal grandTotal) {
    }

    /**
     * One line with cess on the same taxable value as GST (CGST Act s.15, Compensation Cess Act s.8). Exclusive prices
     * add cess on top. MRP-inclusive prices hold both: the taxable value is back-calculated at GST % + cess %, and the tax
     * is split in the proportion GST : cess. With cess 0 this is exactly {@link #line}.
     */
    public static CessLineResult lineWithCess(CessInput in, PriceMode mode, boolean intraState, SplitRounding split) {
        LineInput l = in.line();
        BigDecimal c = orZero(in.cessPct());
        if (c.signum() == 0 || mode == PriceMode.EXCLUSIVE) {
            LineResult r = line(l, mode, intraState, split);
            BigDecimal cess = c.signum() == 0 ? BigDecimal.ZERO : round(div(r.taxable().multiply(c), HUNDRED), 2);
            return new CessLineResult(r.gross(), r.scheme(), r.discount(), r.taxable(), r.gst(), r.cgst(), r.sgst(),
                    r.igst(), cess, r.total().add(cess));
        }
        BigDecimal g = l.gstRate();
        BigDecimal gross = round(l.rate().multiply(l.qty()), 4);
        BigDecimal scheme = round(div(gross.multiply(orZero(l.schemePct())), HUNDRED), 4);
        BigDecimal discount = round(div(gross.subtract(scheme).multiply(orZero(l.discountPct())), HUNDRED), 4);
        BigDecimal amount = gross.subtract(scheme).subtract(discount);
        BigDecimal taxable4 = round(div(amount.multiply(HUNDRED), g.add(c).add(HUNDRED)), 4);
        BigDecimal tax = round(amount.subtract(taxable4), 2);
        BigDecimal cess = round(div(tax.multiply(c), g.add(c)), 2);
        BigDecimal gst = tax.subtract(cess);
        BigDecimal taxable = amount.subtract(tax);
        BigDecimal half = round(div(gst, BigDecimal.TWO), 2);
        BigDecimal first = split == SplitRounding.CGST_FIRST ? half : gst.subtract(half);
        return new CessLineResult(gross, scheme, discount, taxable, gst, intraState ? first : BigDecimal.ZERO,
                intraState ? gst.subtract(first) : BigDecimal.ZERO, intraState ? BigDecimal.ZERO : gst, cess,
                amount);
    }

    /** Whole invoice with cess: sum the stored values, then round the grand total once. */
    public static CessInvoiceResult invoiceWithCess(List<CessInput> inputs, PriceMode mode, boolean intraState,
            SplitRounding split, int roundToPlaces) {
        List<CessLineResult> lines = inputs.stream().map(i -> lineWithCess(i, mode, intraState, split)).toList();
        BigDecimal total = sum(lines.stream().map(CessLineResult::total).toList());
        BigDecimal grand = round(total, roundToPlaces);
        return new CessInvoiceResult(lines, sum(lines.stream().map(CessLineResult::taxable).toList()),
                sum(lines.stream().map(CessLineResult::cgst).toList()),
                sum(lines.stream().map(CessLineResult::sgst).toList()),
                sum(lines.stream().map(CessLineResult::igst).toList()),
                sum(lines.stream().map(CessLineResult::cess).toList()), total, grand.subtract(total), grand);
    }

    /**
     * The rate to bill: the goods' own, or none when the seller may not collect tax (composition or unregistered, GST-07).
     * Twin of {@code chargesGst} in packages/billing-engine; both pass contracts/test-vectors/gst/composition.json.
     */
    public static BigDecimal chargedRate(BigDecimal rate, boolean sellerChargesGst) {
        return sellerChargesGst ? rate : BigDecimal.ZERO;
    }
}
