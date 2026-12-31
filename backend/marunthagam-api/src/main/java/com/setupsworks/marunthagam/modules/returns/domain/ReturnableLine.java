package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;

/** A sold line with how much of it has already come back (DRAFT and POSTED returns, not CANCELLED ones). */
public record ReturnableLine(SoldLine sold, BigDecimal returnedQty) {

    /** How much can still come back. */
    public BigDecimal getReturnableQty() {
        return SalesReturnRules.returnable(sold.getQty(), returnedQty);
    }

    /** As if {@code own} of it had not been returned yet. */
    public ReturnableLine without(BigDecimal own) {
        return new ReturnableLine(sold, returnedQty.subtract(own));
    }
}
