package com.setupsworks.marunthagam.modules.pricing.api;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.orZero;
import static com.setupsworks.marunthagam.common.money.Decimals.round;

import com.setupsworks.marunthagam.common.gst.GstCalculator;
import java.math.BigDecimal;

/** Loose sale and suggested PTR, CALCULATIONS.md sections 7 and 9. Twin of {@code looseSale} / {@code suggestedPtr}. */
public final class PricingEngine {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private PricingEngine() {
    }

    public record LooseSaleResult(BigDecimal looseMrp, BigDecimal stockOutPacks, BigDecimal gross, BigDecimal taxable, BigDecimal gst,
            BigDecimal cgst, BigDecimal sgst, BigDecimal total) {
    }

    /** Per-unit MRP at 4 dp, billed MRP-inclusive; stock leaves in pack terms. The CGST/SGST head order comes from the tenant setting. */
    public static LooseSaleResult looseSale(BigDecimal mrp, BigDecimal unitsPerPack, BigDecimal looseQty, BigDecimal discountPct,
            BigDecimal gstRate, boolean intraState, GstCalculator.SplitRounding split) {
        BigDecimal looseMrp = round(div(mrp, unitsPerPack), 4);
        GstCalculator.LineResult l = GstCalculator.line(new GstCalculator.LineInput(looseMrp, looseQty, discountPct, null, gstRate),
                GstCalculator.PriceMode.MRP_INCLUSIVE, intraState, split);
        return new LooseSaleResult(looseMrp, div(looseQty, unitsPerPack), l.gross(), l.taxable(), l.gst(), l.cgst(), l.sgst(), l.total());
    }

    /** Suggested PTR = MRP / (1 + GST %) x (1 - margin %), 2 dp. A suggestion only: the supplier's bill wins. */
    public static BigDecimal suggestedPtr(BigDecimal mrp, BigDecimal gstRate, BigDecimal marginPct) {
        BigDecimal exGst = div(mrp.multiply(HUNDRED), gstRate.add(HUNDRED));
        return round(div(exGst.multiply(HUNDRED.subtract(orZero(marginPct))), HUNDRED), 2);
    }
}
