package com.setupsworks.marunthagam.modules.taxation.service;

import java.util.List;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseTax;
import com.setupsworks.marunthagam.common.gst.GstCalculator;

import org.springframework.stereotype.Service;

/** {@link PurchaseTax} on the shared {@link GstCalculator}. CGST takes the odd paisa, as in the shared vectors. */
@Service
class PurchaseTaxService implements PurchaseTax {

    @Override
    public Amounts compute(List<Line> lines, boolean intraState, boolean wholeRupees) {
        return compute(lines, intraState, wholeRupees, false);
    }

    @Override
    public Amounts compute(List<Line> lines, boolean intraState, boolean wholeRupees, boolean tradeFirst) {
        var result = GstCalculator.invoice(
                lines.stream().map(l -> new GstCalculator.LineInput(l.rate(), l.qty(), l.discountPct(), l.schemePct(),
                        l.gstRate(), l.cashDiscountPct(), l.specialDiscountPct())).toList(),
                GstCalculator.PriceMode.EXCLUSIVE, intraState, GstCalculator.SplitRounding.CGST_FIRST,
                wholeRupees ? 0 : 2,
                tradeFirst ? GstCalculator.DiscountOrder.TRADE_FIRST : GstCalculator.DiscountOrder.SCHEME_FIRST);
        return new Amounts(
                result.lines().stream().map(r -> new LineAmounts(r.scheme(), r.discount(), r.taxable(), r.cgst(),
                        r.sgst(), r.igst(), r.total())).toList(),
                result.taxable(), result.cgst(), result.sgst(), result.igst(), result.roundOff(), result.grandTotal());
    }
}
