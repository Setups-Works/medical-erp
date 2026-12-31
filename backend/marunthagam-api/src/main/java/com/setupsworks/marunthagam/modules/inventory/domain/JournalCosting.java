package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * IJX-02: repacking moves value, it doesn't make it. The cost of what was taken is shared over what was made in
 * proportion to each line's MRP value, then divided by its quantity (4 decimals, half up).
 */
public final class JournalCosting {

    /** A produced line: its quantity and MRP, both above 0. */
    public record Output(BigDecimal qty, BigDecimal mrp) {
    }

    private JournalCosting() {
    }

    public static List<BigDecimal> unitCosts(BigDecimal totalCost, List<Output> outputs) {
        BigDecimal value = outputs.stream().map(o -> o.qty().multiply(o.mrp())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return outputs.stream().map(o -> totalCost.multiply(o.mrp()).divide(value, 4, RoundingMode.HALF_UP)).toList();
    }
}
