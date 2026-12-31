package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.common.gst.GstCalculator.PriceMode;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems.Item;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock.Batch;

/** A medicine line of a counter bill with its price. {@code convertedFrom}: the medicine first asked for (POS-23), else null. */
public record PricedLine(Item item, Batch batch, BigDecimal looseQty, BigDecimal discountPct, BigDecimal gstRate, BigDecimal cessRate,
        String fefoReason, Item convertedFrom, PosMaths.Line asked, PosMaths.Priced priced) {

    public PricedLine withOffer(BigDecimal amount, PriceMode mode, boolean intraState) {
        return amount.signum() == 0 ? this : new PricedLine(item, batch, looseQty, discountPct, gstRate, cessRate, fefoReason, convertedFrom, asked,
                PosMaths.price(asked.withOffer(amount), mode, intraState));
    }

    /** All GST of the line, without cess. */
    public BigDecimal gst() {
        return priced.cgst().add(priced.sgst()).add(priced.igst());
    }
}
