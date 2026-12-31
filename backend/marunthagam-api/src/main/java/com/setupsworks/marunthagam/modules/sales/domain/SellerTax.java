package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.common.gst.GstCalculator;

/**
 * Whether the firm behind a branch may collect GST (GST-07).
 * {@code composition}: the untaxed bill is a bill of supply of a composition dealer, not one of an unregistered firm.
 */
public record SellerTax(boolean chargesTax, boolean composition) {

    /** The rate to bill: the medicine's own, or none when this firm may not collect tax. */
    public BigDecimal rate(BigDecimal of) {
        return GstCalculator.chargedRate(of, chargesTax);
    }
}
