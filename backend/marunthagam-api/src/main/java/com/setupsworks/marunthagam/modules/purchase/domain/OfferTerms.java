package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;

/**
 * What a supplier charges for one medicine: the price list line, or the rate contract where it is cheaper (PUR-18). The
 * agreed scheme always replaces the listed one; a contract that agrees only a discount applies it to the listed rate.
 */
public record OfferTerms(BigDecimal rate, BigDecimal discountPct, BigDecimal schemeBuy, BigDecimal schemeFree,
        boolean contract) {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** {@code agreed} null or without a rate or discount: the listed price stands. */
    public static OfferTerms of(OfferTerms listed, OfferTerms agreed) {
        if (agreed == null) {
            return listed;
        }
        BigDecimal rate = agreed.rate() == null ? listed.rate() : agreed.rate();
        boolean cheaper = net(rate, agreed.discountPct()).compareTo(net(listed.rate(), listed.discountPct())) < 0;
        boolean scheme = agreed.schemeBuy() != null;
        return new OfferTerms(cheaper ? rate : listed.rate(), cheaper ? agreed.discountPct() : listed.discountPct(),
                scheme ? agreed.schemeBuy() : listed.schemeBuy(), scheme ? agreed.schemeFree() : listed.schemeFree(), cheaper);
    }

    private static BigDecimal net(BigDecimal rate, BigDecimal discountPct) {
        return rate.multiply(HUNDRED.subtract(discountPct));
    }
}
