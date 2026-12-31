package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.util.Map;

/** Bills posted in a window: how many, their total and per tender what came in (CASH = bill total less what was paid another way). */
public record CashFigures(int bills, BigDecimal salesTotal, Map<String, BigDecimal> tenders, BigDecimal refunds,
        BigDecimal voucherCash) {

    /** What the drawer should hold above the float. */
    public BigDecimal cash() {
        return tenders.get("CASH").add(voucherCash).subtract(refunds);
    }
}
