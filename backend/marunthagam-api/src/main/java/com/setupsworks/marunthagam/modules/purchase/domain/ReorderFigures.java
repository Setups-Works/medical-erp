package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import com.setupsworks.marunthagam.modules.inventory.api.Reorder;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts.ItemStock;

/** What a branch should order of one medicine (CALCULATIONS.md section 17), worked out from stock, sales and levels. */
public record ReorderFigures(BigDecimal onHand, BigDecimal onOrder, BigDecimal minQty, BigDecimal maxQty,
        BigDecimal soldQty, BigDecimal avgDailySale, BigDecimal reorderPoint, BigDecimal computedMin,
        BigDecimal computedMax, BigDecimal suggestedQty, List<String> reasons) {

    /** The business's settings: days of sales looked at, days a supplier takes, days of sales to hold. */
    public record Days(int velocity, int lead, int cover) {
    }

    /** {@code wanted} is what the short book asks for; {@code inShortBook} true when the medicine is in it. */
    public static ReorderFigures of(ItemStock level, BigDecimal soldQty, BigDecimal onOrder, boolean inShortBook,
            BigDecimal wanted, Days days) {
        BigDecimal onHand = level == null ? BigDecimal.ZERO : level.onHand();
        BigDecimal min = level == null ? null : level.minQty();
        BigDecimal max = level == null ? null : level.maxQty();
        BigDecimal safety = min == null ? BigDecimal.ZERO : min;
        BigDecimal lead = BigDecimal.valueOf(days.lead());
        BigDecimal window = BigDecimal.valueOf(days.velocity());
        // The point and the average first; the target needs them.
        var basis = Reorder.compute(soldQty, window, lead, safety, BigDecimal.ZERO, onHand, onOrder, BigDecimal.ZERO);
        BigDecimal computedMin = basis.avgDailySale().multiply(lead).setScale(0, RoundingMode.CEILING);
        BigDecimal computedMax = basis.avgDailySale().multiply(BigDecimal.valueOf((long) days.lead() + days.cover()))
                .setScale(0, RoundingMode.CEILING);
        BigDecimal target;
        if (max != null) {
            target = max;
        } else if (level != null && level.reorderQty() != null) {
            target = basis.reorderPoint().add(level.reorderQty());
        } else {
            target = computedMax.add(safety);
        }
        BigDecimal suggested = Reorder.compute(soldQty, window, lead, safety, target, onHand, onOrder, BigDecimal.ZERO)
                .suggestedQty();
        boolean sells = soldQty.signum() > 0;
        boolean low = (min != null || sells) && onHand.add(onOrder).compareTo(basis.reorderPoint()) <= 0
                && suggested.signum() > 0;
        List<String> reasons = new ArrayList<>();
        if (inShortBook) {
            reasons.add("SHORT_BOOK");
            if (wanted != null && wanted.compareTo(suggested) > 0) {
                suggested = wanted;
            }
        }
        if (low) {
            reasons.add(min != null && onHand.compareTo(min) <= 0 ? "BELOW_MINIMUM" : "BELOW_REORDER_POINT");
        }
        return new ReorderFigures(onHand, onOrder, min, max, soldQty, basis.avgDailySale(), basis.reorderPoint(),
                sells ? computedMin : null, sells ? computedMax : null, suggested, List.copyOf(reasons));
    }

    /** False when there is no reason to order the medicine now. */
    public boolean worthShowing() {
        return !reasons.isEmpty();
    }
}
