package com.setupsworks.marunthagam.modules.sales.api;

import static com.setupsworks.marunthagam.common.money.Decimals.div;
import static com.setupsworks.marunthagam.common.money.Decimals.round;
import static com.setupsworks.marunthagam.common.money.Decimals.sum;

import com.setupsworks.marunthagam.common.gst.GstCalculator;
import java.math.BigDecimal;
import java.util.List;

/**
 * Combined distributor bill (WHS-15, CALCULATIONS.md section 22): sale and replacement add, returns subtract, charges carry
 * GST at the rate the tenant setting {@code billing.charges_gst} resolves to (passed in), grand total rounded once.
 */
public final class CombinedBill {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private CombinedBill() {
    }

    public enum Section {
        SALE(1), SALES_RETURN(-1), BRK_EXP_RETURN(-1), REPLACEMENT(1);

        private final int sign;

        Section(int sign) {
            this.sign = sign;
        }

        public int sign() {
            return sign;
        }
    }

    public record Line(Section section, GstCalculator.LineInput input) {
    }

    public record Result(BigDecimal taxableOut, BigDecimal taxableReturns, BigDecimal charges, BigDecimal chargesGst, BigDecimal cgst,
            BigDecimal sgst, BigDecimal igst, BigDecimal total, BigDecimal roundOff, BigDecimal grandTotal) {
    }

    public static Result compute(List<Line> lines, BigDecimal freight, BigDecimal insurance, BigDecimal chargesGstRate, boolean intraState,
            GstCalculator.SplitRounding split) {
        List<GstCalculator.LineResult> results = lines.stream()
                .map(l -> GstCalculator.line(l.input(), GstCalculator.PriceMode.EXCLUSIVE, intraState, split)).toList();
        BigDecimal taxOut = BigDecimal.ZERO;
        BigDecimal taxRet = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            int sign = lines.get(i).section().sign();
            GstCalculator.LineResult r = results.get(i);
            if (sign > 0) {
                taxOut = taxOut.add(r.taxable());
            } else {
                taxRet = taxRet.add(r.taxable());
            }
            BigDecimal s = BigDecimal.valueOf(sign);
            cgst = cgst.add(r.cgst().multiply(s));
            sgst = sgst.add(r.sgst().multiply(s));
            igst = igst.add(r.igst().multiply(s));
        }
        BigDecimal charges = freight.add(insurance);
        BigDecimal chargesGst = round(div(charges.multiply(chargesGstRate), HUNDRED), 2);
        BigDecimal chargesCgst = intraState ? round(div(chargesGst, BigDecimal.TWO), 2) : BigDecimal.ZERO;
        cgst = cgst.add(chargesCgst);
        sgst = sgst.add(intraState ? chargesGst.subtract(chargesCgst) : BigDecimal.ZERO);
        igst = igst.add(intraState ? BigDecimal.ZERO : chargesGst);
        BigDecimal total = sum(List.of(taxOut.subtract(taxRet), charges, cgst, sgst, igst));
        BigDecimal grand = round(total, 0);
        return new Result(taxOut, taxRet, charges, chargesGst, cgst, sgst, igst, total, grand.subtract(total), grand);
    }
}
