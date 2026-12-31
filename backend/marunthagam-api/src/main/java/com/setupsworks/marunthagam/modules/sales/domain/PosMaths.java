package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.function.Function;

import com.setupsworks.marunthagam.common.gst.GstCalculator;
import com.setupsworks.marunthagam.common.gst.GstCalculator.CessInput;
import com.setupsworks.marunthagam.common.gst.GstCalculator.CessLineResult;
import com.setupsworks.marunthagam.common.gst.GstCalculator.LineInput;
import com.setupsworks.marunthagam.common.gst.GstCalculator.PriceMode;
import com.setupsworks.marunthagam.common.gst.GstCalculator.SplitRounding;

/**
 * The arithmetic of a counter bill (CALCULATIONS.md): a line's quantity and unit price, the item discount and the bill
 * discount kept apart (PRC-07, PRC-14), tax by the shared GST engine, the total rounding. Pure.
 */
public final class PosMaths {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** Scale of quantities and unit prices in the database. */
    private static final int SCALE = 4;

    private PosMaths() {
    }

    /** {@code looseUnits} null: {@code qty} is whole or part packs. Otherwise that many units out of a pack. */
    public record Line(BigDecimal packRate, BigDecimal packMrp, BigDecimal unitsPerPack, BigDecimal qty,
            BigDecimal looseUnits, BigDecimal discountPct, BigDecimal billDiscountPct, BigDecimal gstRate,
            BigDecimal cessRate, BigDecimal offerDiscount) {

        public Line(BigDecimal packRate, BigDecimal packMrp, BigDecimal unitsPerPack, BigDecimal qty, BigDecimal looseUnits, BigDecimal discountPct,
                BigDecimal billDiscountPct, BigDecimal gstRate, BigDecimal cessRate) {
            this(packRate, packMrp, unitsPerPack, qty, looseUnits, discountPct, billDiscountPct, gstRate, cessRate, BigDecimal.ZERO);
        }

        /** The amount offers take off this line (PRC-15): after the item discount, before the bill discount. */
        public Line withOffer(BigDecimal amount) {
            return new Line(packRate, packMrp, unitsPerPack, qty, looseUnits, discountPct, billDiscountPct, gstRate, cessRate, amount);
        }
    }

    public record Priced(BigDecimal unitRate, BigDecimal stockPacks, BigDecimal gross, BigDecimal itemDiscount,
            BigDecimal billDiscount, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
            BigDecimal cess, BigDecimal total, boolean aboveMrp, BigDecimal offerDiscount) {
    }

    public record Totals(BigDecimal gross, BigDecimal itemDiscount, BigDecimal billDiscount, BigDecimal taxable,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess, BigDecimal roundOff,
            BigDecimal grandTotal, BigDecimal offerDiscount) {
    }

    public static Priced price(Line l, PriceMode mode, boolean intraState) {
        boolean loose = l.looseUnits() != null;
        BigDecimal rate = loose ? l.packRate().divide(l.unitsPerPack(), SCALE, RoundingMode.HALF_UP) : l.packRate();
        BigDecimal billed = loose ? l.looseUnits() : l.qty();
        BigDecimal stock = loose ? l.looseUnits().divide(l.unitsPerPack(), SCALE, RoundingMode.HALF_UP) : l.qty();
        // Item discount first, then the bill discount on what is left: one percentage for the engine.
        BigDecimal item = l.discountPct();
        BigDecimal bill = l.billDiscountPct();
        BigDecimal combined = item.add(bill).subtract(item.multiply(bill).divide(HUNDRED));
        BigDecimal offer = l.offerDiscount();
        if (offer.signum() > 0) {
            // The amount as a percentage fine enough that the engine's 4-decimal discount is the same amount again.
            BigDecimal gross = rate.multiply(billed);
            BigDecimal afterItem = gross.subtract(gross.multiply(item).divide(HUNDRED));
            BigDecimal off = gross.subtract(afterItem.subtract(offer).multiply(HUNDRED.subtract(bill)).divide(HUNDRED));
            combined = off.multiply(HUNDRED).divide(gross, 16, RoundingMode.HALF_UP).min(HUNDRED);
        }
        CessLineResult r = GstCalculator.lineWithCess(
                new CessInput(new LineInput(rate, billed, combined, null, l.gstRate()), l.cessRate()), mode,
                intraState, SplitRounding.CGST_FIRST);
        BigDecimal itemDiscount = r.gross().multiply(item).divide(HUNDRED, SCALE, RoundingMode.HALF_UP)
                .min(r.discount());
        // PRC-08: what the customer pays for the line never passes the printed price of what they take. A loose unit
        // price is rounded to 4 decimals, so it may pass the exact part-pack price by under a paisa.
        BigDecimal packs = loose ? l.looseUnits().divide(l.unitsPerPack(), 10, RoundingMode.HALF_UP) : l.qty();
        BigDecimal ceiling = l.packMrp().multiply(packs).setScale(2, RoundingMode.HALF_UP)
                .add(loose ? new BigDecimal("0.01") : BigDecimal.ZERO);
        boolean aboveMrp = l.packRate().compareTo(l.packMrp()) > 0
                || r.total().setScale(2, RoundingMode.HALF_UP).compareTo(ceiling) > 0;
        BigDecimal offerDiscount = offer.min(r.discount().subtract(itemDiscount));
        return new Priced(rate, stock, r.gross(), itemDiscount, r.discount().subtract(itemDiscount).subtract(offerDiscount), r.taxable(),
                r.cgst(), r.sgst(), r.igst(), r.cess(), r.total(), aboveMrp, offerDiscount);
    }

    public static Totals totals(List<Priced> lines, boolean roundToRupee) {
        BigDecimal total = sum(lines, Priced::total);
        BigDecimal grand = total.setScale(roundToRupee ? 0 : 2, RoundingMode.HALF_UP);
        return new Totals(sum(lines, Priced::gross), sum(lines, Priced::itemDiscount),
                sum(lines, Priced::billDiscount), sum(lines, Priced::taxable), sum(lines, Priced::cgst),
                sum(lines, Priced::sgst), sum(lines, Priced::igst), sum(lines, Priced::cess), grand.subtract(total),
                grand, sum(lines, Priced::offerDiscount));
    }

    private static BigDecimal sum(List<Priced> lines, Function<Priced, BigDecimal> of) {
        return lines.stream().map(of).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
